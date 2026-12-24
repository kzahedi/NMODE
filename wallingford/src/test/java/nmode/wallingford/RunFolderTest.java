package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import nmode.donnington.Task;
import nmode.donnington.Values;
import nmode.reading.NetworkJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunFolderTest {
  private static final List<String> FILES =
      List.of(
          "config.json", "generations.csv", "individuals.csv", "networks.jsonl", "best.json", "checkpoint.json", "lock");

  @TempDir Path temp;

  private static RunConfig config() {
    var task = new Follow();
    return new RunConfig(
        7,
        task,
        new Values(task.parameters(), Map.of("steps", "10")),
        new NetworkPlan(Transfer.SIGMOID, SynapseMode.CONVENTIONAL, null, null),
        EvolutionSettings.of(Map.of("populationSize", "20", "lostSynapse", "0.2", "synapseCost", "0.1")));
  }

  private static void run(RunFolder folder, Evolution evolution, int generations) throws Exception {
    for (int i = 0; i < generations; i++) {
      folder.append(evolution.next(), evolution);
    }
  }

  private RunFolder complete(String name, int threads, int generations) throws Exception {
    RunFolder folder = RunFolder.create(temp.resolve(name), config(), n -> new Follow());
    try (var evolution = new Evolution(config(), threads)) {
      run(folder, evolution, generations);
    }
    folder.close();
    return folder;
  }

  private static void assertSameFiles(Path expected, Path actual) throws IOException {
    for (Path folder : List.of(expected, actual)) {
      try (var files = Files.list(folder)) {
        assertEquals(new HashSet<>(FILES), files.map(f -> f.getFileName().toString()).collect(Collectors.toSet()));
      }
    }
    for (String file : FILES) {
      assertArrayEquals(
          Files.readAllBytes(expected.resolve(file)), Files.readAllBytes(actual.resolve(file)), file);
    }
  }

  @Test
  void equalRunsGiveEqualFilesOnAnyNumberOfThreads() throws Exception {
    assertSameFiles(complete("one", 1, 12).path(), complete("many", 6, 12).path());
  }

  @Test
  void resumedRunGivesTheSameFiles() throws Exception {
    Path whole = complete("whole", 2, 12).path();
    Path part = complete("part", 2, 5).path();
    // As if the program had crashed in the middle of generation 6.
    Files.writeString(part.resolve("generations.csv"), "6,20,1.0", java.nio.file.StandardOpenOption.APPEND);
    Files.writeString(part.resolve("individuals.csv"), "6,1,0,1,1.0,1.0,0,0,0\n6,", java.nio.file.StandardOpenOption.APPEND);
    Files.writeString(part.resolve("networks.jsonl"), "{\"id\":99999,\"net", java.nio.file.StandardOpenOption.APPEND);
    RunFolder folder = RunFolder.open(part, n -> new Follow());
    try (var evolution = folder.resume(3)) {
      assertEquals(5, evolution.state().generation());
      run(folder, evolution, 7);
    }
    assertSameFiles(whole, part);
  }

  @Test
  void whatACrashLeftBehindTheCheckpointIsNotShown() throws Exception {
    RunFolder folder = complete("run", 2, 5);
    List<RunFolder.Entry> expected = folder.individuals();
    for (String rest : List.of("6,1,0,1,1.0,1.0,0,0,0\n6,", "7", "\n6,1,0")) {
      Files.writeString(folder.path().resolve("individuals.csv"), rest, java.nio.file.StandardOpenOption.APPEND);
      assertEquals(expected, folder.individuals());
    }
    assertEquals(5, expected.getLast().generation());
    assertThrows(IllegalArgumentException.class, () -> folder.genome(1_000_000));
    Files.delete(folder.path().resolve("checkpoint.json"));
    assertEquals(List.of(), folder.individuals());
  }

  @Test
  void runWithoutCheckpointStartsAgain() throws Exception {
    Path whole = complete("whole", 2, 3).path();
    RunFolder folder = RunFolder.create(temp.resolve("empty"), config(), n -> new Follow());
    try (var evolution = folder.resume(1)) {
      run(folder, evolution, 3);
    }
    assertSameFiles(whole, folder.path());
  }

  @Test
  void anyIndividualCanBeFoundAgain() throws Exception {
    RunFolder folder = RunFolder.create(temp.resolve("run"), config(), n -> new Follow());
    var all = new HashSet<Individual>();
    try (var evolution = new Evolution(config(), 4)) {
      for (int i = 0; i < 8; i++) {
        if (i == 4) {
          evolution.change(config().evolution().with("newNeuron", "0.9"));
        }
        Generation g = evolution.next();
        folder.append(g, evolution);
        all.addAll(g.individuals());
      }
    }
    assertTrue(all.stream().anyMatch(i -> i.offspring() == 0) && all.size() > 100);
    for (Individual i : all) {
      assertEquals(i.genome(), folder.genome(i.id()), "individual " + i.id());
    }
    assertEquals(
        NetworkJson.read(folder.path().resolve("best.json")).neurons().size(),
        folder.config().network().first(new Follow().create(config().taskSettings()).spec(), config().evolution())
            .genome().neurons().size() + bestHidden(folder));
    assertThrows(IllegalArgumentException.class, () -> folder.genome(1_000_000));
  }

  private static int bestHidden(RunFolder folder) throws IOException {
    String[] last = Files.readAllLines(folder.path().resolve("generations.csv")).getLast().split(",");
    return Integer.parseInt(last[7]);
  }

  @Test
  void configurationSurvivesTheFile() throws Exception {
    RunConfig config = config().changed(4, EvolutionSettings.of(Map.of("dale", "true", "weightStep", "0.125")));
    RunConfig read = RunFolder.readConfig(RunFolder.configText(config), "test", n -> new Follow());
    assertEquals(config.evolution(), read.evolution());
    assertEquals(config.changes(), read.changes());
    assertNull(read.changes().getFirst().task());
    assertEquals(config.taskSettings(), read.taskSettings());
    assertEquals(config.network(), read.network());
    assertEquals(config.seed(), read.seed());
  }

  /** Otherwise a run whose points come from a measure cannot be opened again. */
  @Test
  void everySettingOfATaskSurvivesTheFile() throws Exception {
    Task yars = nmode.donnington.Tasks.named("yars");
    var before = new Values(yars.parameters(), Map.of());
    var after =
        before.with("measures", "Landings = times on (contact*) 0..5").with("score", "Landings: -0.2").with("steps", "77");
    RunConfig config =
        new RunConfig(1, yars, before, NetworkPlan.STANDARD, EvolutionSettings.of(Map.of()))
            .changed(3, after, EvolutionSettings.of(Map.of()));
    RunConfig read = RunFolder.readConfig(RunFolder.configText(config), "test", nmode.donnington.Tasks::named);
    assertEquals(before, read.taskAt(2));
    assertEquals(after, read.taskAt(3));
    var fromTheStart = new RunConfig(1, yars, after, NetworkPlan.STANDARD, EvolutionSettings.of(Map.of()));
    assertEquals(after, RunFolder.readConfig(RunFolder.configText(fromTheStart), "test", nmode.donnington.Tasks::named).taskSettings());
  }

  /** So that the run stays what it was when the file changes later. */
  @Test
  void anExperimentStaysWithItsRun() throws Exception {
    Path file = temp.resolve("Wait.java");
    String text = "class Wait extends Experiment { Wait() { robot(\"r.json\"); parameters(\"speed\", 2); evolution(\"keepBest\", 7); }\n"
        + "  protected void step(double[] p) {}\n  protected double score(double[] p) { return p[0]; } }\n";
    Files.writeString(file, text);
    Task task = nmode.donnington.Experiments.from(file);
    var config =
        new RunConfig(
            1, task, new Values(task.parameters(), Map.of("speed", "3")), NetworkPlan.STANDARD, EvolutionSettings.of(task, Map.of()));
    String saved = RunFolder.configText(config);
    Files.delete(file);
    RunConfig read = RunFolder.readConfig(saved, "config.json", n -> { throw new IllegalStateException("not by its name"); });
    assertEquals(text, read.task().source());
    assertEquals(3, read.taskSettings().number("speed"));
    assertEquals("7", read.evolution().text("keepBest"));
    assertEquals(saved, RunFolder.configText(read));
    String strange = saved.replace("return p[0];", "return p[0] + 1;");
    var e = assertThrows(IOException.class, () -> RunFolder.readConfig(strange, "config.json", n -> null));
    assertTrue(e.getMessage().contains("Wait.java, which was never used on this computer"), e.getMessage());
  }

  @Test
  void shortConfigurationIsEnough() throws Exception {
    RunConfig config =
        RunFolder.readConfig(
            "{\"format\":\"nmode-run\",\"version\":1,\"task\":{\"name\":\"follow\"}}", "test", n -> new Follow());
    assertEquals(EvolutionSettings.standard(), config.evolution());
    assertEquals(NetworkPlan.STANDARD, config.network());
  }

  @Test
  void mistakesInTheConfigurationAreNamed() {
    assertMessage("\"evolution\":{\"wieghtStep\":1}", "wieghtStep");
    assertMessage("\"evolution\":{\"weightStep\":-1}", "weightStep must be from 0 to 100");
    assertMessage("\"evolution\":{\"populationSize\":2.5}", "whole number");
    assertMessage("\"sede\":1", "sede");
    assertMessage("\"network\":{\"learningRule\":\"Hebb\"}", "Hebb");
    assertMessage("\"seed\":", "line 1");
  }

  private static void assertMessage(String entry, String expected) {
    String text = "{\"format\":\"nmode-run\",\"version\":1,\"task\":{\"name\":\"follow\"}," + entry + "}";
    var e = assertThrows(IOException.class, () -> RunFolder.readConfig(text, "my.json", n -> new Follow()));
    assertTrue(e.getMessage().contains(expected) && e.getMessage().startsWith("my.json"), e.getMessage());
  }

  @Test
  void onlyOneAtATimeEvolvesARun() throws Exception {
    RunFolder first = RunFolder.create(temp.resolve("run"), config(), n -> new Follow());
    RunFolder second = RunFolder.open(first.path(), n -> new Follow());
    try (var evolution = new Evolution(config(), 1)) {
      run(first, evolution, 2);
      var e = assertThrows(IOException.class, () -> second.resume(1));
      assertTrue(e.getMessage().contains("in use"), e.getMessage());
      assertEquals(2, second.individuals().getLast().generation());
      run(first, evolution, 1);
    }
    first.close();
    try (second;
        var evolution = second.resume(1)) {
      assertEquals(3, evolution.state().generation());
    }
  }

  /** The other program is a real one, because locks within one program work differently. */
  @Test
  void crashOfAnotherProgramDoesNotBlockTheRun() throws Exception {
    RunFolder folder = complete("run", 1, 2);
    Path source = temp.resolve("Holder.java");
    Files.writeString(
        source,
        """
        void main(String[] args) throws Exception {
          var file = new java.io.RandomAccessFile(args[0], "rw");
          System.out.println(file.getChannel().tryLock() != null);
          Thread.sleep(60_000);
        }
        """);
    Process other =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), source.toString(),
                folder.path().resolve("lock").toString())
            .redirectErrorStream(true)
            .start();
    try (var out = other.inputReader()) {
      assertEquals("true", out.readLine());
      assertThrows(IOException.class, () -> folder.resume(1));
      assertThrows(IOException.class, () -> folder.resume(1));
    } finally {
      other.destroyForcibly().waitFor();
    }
    try (folder;
        var evolution = folder.resume(1)) {
      assertEquals(2, evolution.state().generation());
    }
  }

  @Test
  void neverOverwritesARun() throws Exception {
    complete("run", 1, 1);
    assertThrows(IOException.class, () -> RunFolder.create(temp.resolve("run"), config(), n -> new Follow()));
  }
}
