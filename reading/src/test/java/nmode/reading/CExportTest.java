package nmode.reading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CExportTest {
  private static final int NETWORKS = 60;
  private static final int STEPS = 40;

  /**
   * For each step: the state before and the inputs in, the state after and the outputs out. The first step starts from
   * a reset instead.
   */
  private static final String RUN =
      """
      #include <stdio.h>

      static double number(void) {
        double value = 0;
        if (scanf("%lf", &value) != 1) {
          printf("input ends too early\\n");
        }
        return value;
      }

      #define RUN(net) \\
        do { \\
          net##_state state; \\
          double in[net##_inputs + 1]; \\
          double out[net##_outputs + 1]; \\
          int step, i; \\
          net##_reset(&state); \\
          for (step = 0; step < STEPS; step++) { \\
            for (i = 0; step > 0 && i < net##_neurons; i++) { \\
              state.activation[i] = number(); \\
              state.output[i] = number(); \\
            } \\
            for (i = 0; i < net##_inputs; i++) { \\
              in[i] = number(); \\
            } \\
            net##_step(&state, in, out); \\
            for (i = 0; i < net##_neurons; i++) { \\
              printf("%.17g\\n%.17g\\n", state.activation[i], state.output[i]); \\
            } \\
            for (i = 0; i < net##_outputs; i++) { \\
              printf("%.17g\\n", out[i]); \\
            } \\
          } \\
        } while (0)

      """;

  @TempDir Path folder;

  /**
   * Single steps, because a difference in the last digit of exp grows in a free run. All networks go into one program,
   * which also shows that they do not disturb each other.
   */
  @Test
  void computesTheSameAsTheNetwork() throws Exception {
    requireCompiler();
    List<Genome> genomes = genomes();
    var input = new StringBuilder();
    var expected = new ArrayList<Double>();
    var names = new ArrayList<String>();
    var random = new Random(4);
    var program = new StringBuilder();
    var calls = new StringBuilder();
    for (int n = 0; n < genomes.size(); n++) {
      Genome genome = genomes.get(n);
      Files.writeString(folder.resolve("net" + n + ".c"), CExport.toC(genome, "net" + n));
      program.append("#include \"net").append(n).append(".c\"\n");
      calls.append("  RUN(net").append(n).append(");\n");
      record(genome, "network " + n, random, input, expected, names);
    }
    program.append("#define STEPS ").append(STEPS).append('\n').append(RUN);
    program.append("int main(void) {\n").append(calls).append("  return 0;\n}\n");
    Files.writeString(folder.resolve("main.c"), program);
    Files.writeString(folder.resolve("input.txt"), input);

    assertEquals("", compile("main.c", "-o", "main", "-lm"));
    String[] actual = run("input.txt", folder.resolve("main").toString()).split("\n");
    assertEquals(expected.size(), actual.length);
    for (int i = 0; i < actual.length; i++) {
      double e = expected.get(i);
      double a = Double.parseDouble(actual[i]);
      int place = i;
      assertTrue(
          Math.abs(e - a) <= 1e-12 * Math.max(1, Math.abs(e)),
          () -> names.get(place) + ": expected " + e + ", got " + a);
    }
  }

  /** Also as a file of its own, and for extreme numbers. */
  @Test
  void compilesAloneWithoutWarnings() throws Exception {
    requireCompiler();
    var neurons = new ArrayList<NeuronGene>();
    var synapses = new ArrayList<SynapseGene>();
    double[] values = {Double.MIN_VALUE, Double.MAX_VALUE, -0.0, 1e-300, 1 / 3.0, 1e16};
    for (int i = 0; i < values.length; i++) {
      neurons.add(NeuronGene.of(NeuronType.HIDDEN).withBias(values[i]).withKappa(-values[i]).withLevels(1e200, -1e200));
      synapses.add(SynapseGene.of(i, 0, values[i]));
    }
    var genome = Genome.of(Transfer.SIGMOID, neurons, synapses);
    var infinite = new Genome(Transfer.TANH, SynapseMode.DYNAMIC, null, List.of(), neurons, synapses);
    Files.writeString(folder.resolve("alone.c"), CExport.toC(genome, "alone"));
    Files.writeString(folder.resolve("infinite.c"), CExport.toC(infinite, "infinite"));
    assertEquals("", compile("-c", "alone.c"));
    assertEquals("", compile("-c", "infinite.c"));
  }

  @Test
  void aLearningRuleCannotBeExported() {
    var genome =
        new Genome(Transfer.TANH, SynapseMode.DYNAMIC, "my rule", List.of(), List.of(), List.of());
    var e = assertThrows(IllegalArgumentException.class, () -> CExport.toC(genome, "net"));
    assertTrue(e.getMessage().contains("\"my rule\" changes the weights"), e.getMessage());
    // With conventional synapses the network does not use the rule either.
    CExport.toC(Genome.of(Transfer.TANH, List.of(), List.of()).withLearningRule("my rule"), "net");
  }

  @Test
  void theNameMustWorkInC() {
    var genome = Genome.of(Transfer.TANH, List.of(), List.of());
    for (String name : new String[] {"", "1net", "my net", "net-1", "_net", "käfer"}) {
      assertThrows(IllegalArgumentException.class, () -> CExport.toC(genome, name), name);
    }
  }

  private static List<Genome> genomes() {
    var genomes = new ArrayList<Genome>();
    var random = new Random(3);
    while (genomes.size() < NETWORKS) {
      genomes.add(Genomes.random(random).withLearningRule(null));
    }
    // Some of these would give warnings about unused things.
    var input = NeuronGene.of(NeuronType.INPUT).withBias(0.5);
    var output = NeuronGene.of(NeuronType.OUTPUT).withBias(30);
    for (List<NeuronGene> neurons :
        List.<List<NeuronGene>>of(List.of(), List.of(input), List.of(output), List.of(input, output))) {
      genomes.add(Genome.of(Transfer.TANH, neurons, List.of()));
    }
    // Far beyond the point where exp overflows (bug 3).
    genomes.add(Genome.of(Transfer.TANH, List.of(input, output), List.of(SynapseGene.of(0, 1, -5000))));
    genomes.add(Genome.of(Transfer.SIGMOID, List.of(input, output), List.of(SynapseGene.of(0, 1, -5000))));
    return genomes;
  }

  private static void record(
      Genome genome, String name, Random random, StringBuilder input, List<Double> expected, List<String> names) {
    var network = new Network(genome);
    double[] in = new double[network.inputs()];
    double[] out = new double[network.outputs()];
    for (int step = 0; step < STEPS; step++) {
      for (int i = 0; step > 0 && i < network.size(); i++) {
        network.setActivation(i, 4 * random.nextDouble() - 2);
        network.setOutput(i, 2 * random.nextDouble() - 1);
        input.append(network.activation(i)).append(' ').append(network.output(i)).append('\n');
      }
      for (int i = 0; i < in.length; i++) {
        in[i] = 2 * random.nextDouble() - 1;
        input.append(in[i]).append('\n');
      }
      network.step(in, out);
      for (int i = 0; i < network.size(); i++) {
        expected.add(network.activation(i));
        names.add("%s, step %d, activation of neuron %d".formatted(name, step, i));
        expected.add(network.output(i));
        names.add("%s, step %d, output of neuron %d".formatted(name, step, i));
      }
      for (int i = 0; i < out.length; i++) {
        expected.add(out[i]);
        names.add("%s, step %d, output number %d".formatted(name, step, i));
      }
    }
  }

  private void requireCompiler() throws Exception {
    try {
      run(null, "cc", "--version");
    } catch (IOException e) {
      abort("Skipped: this machine has no C compiler named cc, so the C export is not tested");
    }
  }

  /** The messages of the compiler. */
  private String compile(String... arguments) throws Exception {
    var command = new ArrayList<>(List.of("cc", "-std=c99", "-Wall", "-Wextra", "-pedantic", "-Werror"));
    command.addAll(List.of(arguments));
    return run(null, command.toArray(String[]::new));
  }

  private String run(String input, String... command) throws Exception {
    // Into a file, because a program waits when nobody reads its output.
    Path output = Files.createTempFile(folder, "output", ".txt");
    var builder = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true);
    builder.redirectOutput(output.toFile());
    if (input != null) {
      builder.redirectInput(folder.resolve(input).toFile());
    }
    Process process = builder.start();
    try {
      assertTrue(process.waitFor(60, TimeUnit.SECONDS), "takes too long: " + String.join(" ", command));
    } finally {
      process.destroyForcibly();
    }
    String text = Files.readString(output);
    assertEquals(0, process.exitValue(), text);
    return text;
  }
}
