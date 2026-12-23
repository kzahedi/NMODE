package nmode.cholsey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Every recorded step of the original code, each started from the recorded state before it. */
class RecordedStepsTest {
  static Stream<Path> networks() throws IOException {
    return Stream.concat(Recorded.folders("networks").stream(), Recorded.folders("special-networks").stream());
  }

  static Stream<Path> withEmptyRule() throws IOException {
    return Recorded.folders("learning-rules/Empty").stream();
  }

  @ParameterizedTest
  @MethodSource("networks")
  void networkMakesTheSameSteps(Path folder) throws IOException {
    check(folder, Recorded.genome(folder, null), 50);
  }

  @ParameterizedTest
  @MethodSource("withEmptyRule")
  void ruleMakesTheSameSteps(Path folder) throws IOException {
    check(folder, Recorded.genome(folder, "__Emtpy"), 40);
  }

  @ParameterizedTest
  @MethodSource("networks")
  void weightsBeforeTheFirstStepAreTheSame(Path folder) throws IOException {
    Genome genome = Recorded.genome(folder, null);
    var network = new Network(genome);
    List<Map<String, String>> rows = Recorded.table(folder.resolve("synapses.csv"));
    for (int i = 0; i < rows.size(); i++) {
      assertEquals(Recorded.number(rows.get(i), "effective"), genome.weight(genome.synapses().get(i)));
      assertEquals(Recorded.number(rows.get(i), "effective"), network.weight(i));
    }
  }

  private static void check(Path folder, Genome genome, int expectedSteps) throws IOException {
    var network = new Network(genome);
    List<Map<String, String>> rows = Recorded.table(folder.resolve("steps.csv"));
    boolean levels = rows.getFirst().containsKey("bias0");
    int checked = 0;
    for (int r = 1; r < rows.size(); r++) {
      Map<String, String> before = rows.get(r - 1);
      Map<String, String> after = rows.get(r);
      if (after.get("step").equals("0")) {
        continue; // A new run starts here.
      }
      for (int i = 0; i < network.size(); i++) {
        NeuronType type = genome.neurons().get(i).type();
        if (levels) {
          network.setBias(i, Recorded.number(before, "bias" + i));
          if (type == NeuronType.OUTPUT || type == NeuronType.HIDDEN) {
            network.setLevels(i, Recorded.number(before, "transmitter" + i), Recorded.number(before, "receptor" + i));
          }
        }
        network.setActivation(i, Recorded.number(before, "activation" + i));
        network.setOutput(i, Recorded.number(before, "output" + i));
      }
      int[] inputs = genome.indices(NeuronType.INPUT);
      for (int i = 0; i < inputs.length; i++) {
        network.setInput(i, Recorded.number(after, "activation" + inputs[i]));
      }
      network.step();
      for (int i = 0; i < network.size(); i++) {
        close(after, "activation" + i, network.activation(i), folder, r);
        close(after, "output" + i, network.output(i), folder, r);
        if (levels) {
          close(after, "bias" + i, network.bias(i), folder, r);
          close(after, "transmitter" + i, network.transmitter(i), folder, r);
          close(after, "receptor" + i, network.receptor(i), folder, r);
        }
      }
      checked++;
    }
    assertEquals(expectedSteps, checked, "steps checked");
  }

  /** exp may differ in the last digit between processors. */
  private static void close(Map<String, String> row, String name, double actual, Path folder, int line) {
    double expected = Recorded.number(row, name);
    assertTrue(
        Math.abs(expected - actual) <= 1e-12 * Math.max(1, Math.abs(expected)),
        () -> "%s, row %d, %s: expected %s, got %s".formatted(folder.getFileName(), line, name, expected, actual));
  }
}
