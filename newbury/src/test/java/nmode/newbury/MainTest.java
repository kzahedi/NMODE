package nmode.newbury;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import nmode.reading.NetworkJson;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {
  private static final Path EXAMPLES = Path.of(System.getProperty("reference.dir")).resolveSibling("examples");

  @TempDir Path temp;

  private String output;

  private int call(Object... args) {
    var bytes = new ByteArrayOutputStream();
    var stream = new PrintStream(bytes, true, StandardCharsets.UTF_8);
    int code = Main.run(stream, stream, java.util.Arrays.stream(args).map(Object::toString).toArray(String[]::new));
    output = bytes.toString(StandardCharsets.UTF_8);
    return code;
  }

  private void works(Object... args) {
    assertEquals(0, call(args), output);
  }

  private void fails(int code, String message, Object... args) {
    assertEquals(code, call(args), output);
    assertTrue(output.contains(message), output);
    assertTrue(!output.contains("Exception") && !output.contains("\tat "), output);
  }

  @Test
  void helpAndLists() {
    works();
    assertEquals(Main.HELP, output);
    works("tasks");
    assertTrue(output.contains("segments") && output.contains("yars:"));
    works("settings");
    assertTrue(output.contains("selectionStrength") && output.contains("0.55"));
  }

  @Test
  void balancesAPoleAndReplaysIt() throws IOException {
    Path run = temp.resolve("run");
    works("run", run, "--config", EXAMPLES.resolve("pole-1.json"), "--target", 90, "--threads", 2);
    assertTrue(output.contains("Reached 90.0"), output);
    works("replay", run, "--trials", 20, "--seed", 500, "--trace", temp.resolve("trace.csv"));
    double mean = Double.parseDouble(output.strip().substring(output.strip().lastIndexOf(' ') + 1));
    assertTrue(mean > 70, output);
    assertEquals(1001, Files.readAllLines(temp.resolve("trace.csv")).size());
  }

  @Test
  void resumedRunEqualsAnUninterruptedOne() throws IOException {
    works("run", temp.resolve("a"), "--task", "parity", "--generations", 6, "--seed", 3, "--threads", 1);
    works("run", temp.resolve("b"), "--task", "parity", "--generations", 2, "--seed", 3, "--threads", 2);
    works("resume", temp.resolve("b"), "--generations", 6);
    for (String file : List.of("generations.csv", "individuals.csv", "networks.jsonl", "checkpoint.json")) {
      assertArrayEquals(
          Files.readAllBytes(temp.resolve("a").resolve(file)), Files.readAllBytes(temp.resolve("b").resolve(file)));
    }
  }

  @Test
  void everyExampleStarts() throws IOException {
    try (var examples = Files.list(EXAMPLES)) {
      for (Path example : examples.filter(e -> e.toString().endsWith(".json")).toList()) {
        works("run", temp.resolve(example.getFileName()), "--config", example, "--generations", 1);
      }
    }
  }

  @Test
  void convertsAndExtracts() throws IOException {
    works("run", temp.resolve("run"), "--task", "parity", "--generations", 2, "--threads", 1);
    works("extract", temp.resolve("run"), "--id", 5, "--to", temp.resolve("five.json"));
    works("convert", temp.resolve("five.json"), temp.resolve("five.c"));
    works("convert", temp.resolve("five.json"), temp.resolve("five.gml"));
    assertTrue(Files.readString(temp.resolve("five.c")).contains("five"));
    assertTrue(Files.readString(temp.resolve("five.gml")).startsWith("graph"));
    works("show", temp.resolve("five.json"));
    assertTrue(output.contains("output"));
  }

  @Test
  void analyses() throws IOException {
    Path network = temp.resolve("two.json");
    NetworkJson.write(
        Genome.of(
            Transfer.SIGMOID,
            List.of(NeuronGene.of(NeuronType.OUTPUT).withBias(-2), NeuronGene.of(NeuronType.OUTPUT).withBias(3)),
            List.of(SynapseGene.of(0, 0, -20), SynapseGene.of(0, 1, -6), SynapseGene.of(1, 0, 6))),
        network);
    works("analyse", "transient", network, "--steps", 50);
    // With the start and the names of the columns.
    assertEquals(52, output.lines().count());
    for (String tool : List.of("bifurcation", "liapunov")) {
      works("analyse", tool, network, "--vary", "bias0=-4:4", "--points", 11, "--steps", 20, "--warmup", 50);
      assertTrue(output.lines().count() >= 12, tool + "\n" + output);
    }
    works("analyse", "basins", network, "--vary", "start0=-9:3", "--and", "start1=-3:9", "--points", 5);
    assertTrue(output.lines().count() >= 26);
    works("analyse", "periods", network, "--vary", "weight0=-20:0", "--and", "bias1=-3:3", "--points", 5);
    assertEquals(26, output.lines().count());
    works("analyse", "returnmap", network, "--steps", 30, "--to", temp.resolve("map.csv"));
    assertEquals(31, Files.readAllLines(temp.resolve("map.csv")).size());
    works("analyse", "centrality", network);
    assertEquals(3, output.lines().count());
    fails(2, "no neuron 7", "analyse", "bifurcation", network, "--vary", "bias7=0:1");
    fails(2, "--vary", "analyse", "bifurcation", network);
    fails(2, "Known:", "analyse", "nonsense", network);
  }

  @Test
  void mistakesAreExplained() throws IOException {
    fails(2, "nmode help", "nonsense");
    fails(2, "folder", "run");
    fails(2, "--task or --config", "run", temp.resolve("x"));
    fails(1, "nosuchtask", "run", temp.resolve("x"), "--task", "nosuchtask");
    fails(2, "Unknown setting wrong", "run", temp.resolve("x"), "--task", "pole", "--set", "wrong=1");
    fails(1, "weightStep", "run", temp.resolve("x"), "--task", "pole", "--set", "weightStep=much");
    fails(2, "whole number", "run", temp.resolve("x"), "--task", "pole", "--generations", "ten");
    fails(2, "missing after --task", "run", temp.resolve("x"), "--task");
    fails(2, "Known here", "resume", temp.resolve("x"), "--task", "pole");
    fails(1, "holds no run", "resume", temp.resolve("x"));
    fails(1, "no file", "show", temp.resolve("none.json"));
    Files.writeString(temp.resolve("bad.json"), "{");
    fails(1, "bad.json", "show", temp.resolve("bad.json"));
    assertTrue(Files.notExists(temp.resolve("x")));
    works("run", temp.resolve("x"), "--task", "parity", "--generations", 1);
    fails(1, "already holds a run", "run", temp.resolve("x"), "--task", "parity");
  }
}
