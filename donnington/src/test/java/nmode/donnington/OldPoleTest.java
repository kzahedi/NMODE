package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Against what was recorded from the original pole demo, see reference/README.md. */
class OldPoleTest {
  @ParameterizedTest
  @CsvSource({"steps.csv, 1000", "special-steps.csv, 675"})
  void makesTheRecordedSteps(String file, int expectedRows) throws IOException {
    var pole = pole(Map.of());
    List<Row> rows = table(file);
    assertEquals(expectedRows, rows.size());
    for (Row row : rows) {
      pole.set(row.number("x"), row.number("angle"), row.number("xSpeed"), row.number("angleSpeed"));
      assertEquals(Boolean.parseBoolean(row.text("failed")), pole.move(row.number("force")), row.toString());
      close(row, "xAfter", pole.x(), 1e-12);
      close(row, "angleAfter", pole.angle(), 1e-12);
      close(row, "xSpeedAfter", pole.xSpeed(), 1e-12);
      close(row, "angleSpeedAfter", pole.angleSpeed(), 1e-12);
    }
  }

  @ParameterizedTest
  @CsvSource({"evaluations.csv, 60", "special-evaluations.csv, 64"})
  void givesTheRecordedFitness(String file, int expectedRows) throws IOException {
    List<Row> rows = table(file);
    assertEquals(expectedRows, rows.size());
    for (Row row : rows) {
      int inputs = row.has("inputs") ? row.whole("inputs") : 4;
      int maxSteps = row.has("maxSteps") ? row.whole("maxSteps") : 1000;
      int scored = row.has("scoredSteps") ? row.whole("scoredSteps") : 1000;
      var pole =
          pole(Map.of("speeds", "" + (inputs == 4), "steps", "" + scored, "warmUp", "" + (maxSteps - scored)));
      var trial = new Trial(controller(row, inputs), startingAt(pole, row), 0);
      trial.network().setActivation(inputs, row.number("startActivation"));
      double fitness = trial.finish();
      assertEquals(row.whole("steps"), trial.steps(), row.toString());
      close(row, "fitness", fitness, 1e-9);
    }
  }

  private static Network controller(Row row, int inputs) {
    boolean sigmoid = row.has("transfer") && row.text("transfer").equals("sigm");
    var neurons = new ArrayList<NeuronGene>();
    var synapses = new ArrayList<SynapseGene>();
    String[] weights = {"wX", "wAngle", "wXSpeed", "wAngleSpeed"};
    for (int i = 0; i < inputs; i++) {
      neurons.add(NeuronGene.of(NeuronType.INPUT));
      synapses.add(SynapseGene.of(i, inputs, row.number(weights[i])));
    }
    neurons.add(NeuronGene.of(NeuronType.OUTPUT).withBias(row.number("bias")).withKappa(row.number("kappa")));
    if (row.has("wSelf")) {
      synapses.add(SynapseGene.of(inputs, inputs, row.number("wSelf")));
    }
    return new Network(Genome.of(sigmoid ? Transfer.SIGMOID : Transfer.TANH, neurons, synapses));
  }

  /** The same pole, but it starts where the recorded one did. */
  private static Environment startingAt(OldPole pole, Row row) {
    return new Environment() {
      @Override
      public Spec spec() {
        return pole.spec();
      }

      @Override
      public double[] reset(long seed) {
        return pole.start(row.number("startX"), row.number("startAngle"));
      }

      @Override
      public Step step(double[] motors) {
        return pole.step(motors);
      }
    };
  }

  @Test
  void startIsRandomAndRepeatable() {
    var pole = pole(Map.of());
    double[] first = pole.reset(1);
    double farthest = 0;
    double steepest = 0;
    for (int seed = 0; seed < 500; seed++) {
      double[] start = pole.reset(seed);
      farthest = Math.max(farthest, Math.abs(start[0]));
      steepest = Math.max(steepest, Math.abs(start[1]));
      assertEquals(0, start[2]);
      assertEquals(0, start[3]);
    }
    assertTrue(farthest > 1.77 && farthest <= 1.8, "x " + farthest);
    assertTrue(steepest > 0.205 && steepest <= Math.PI / 15, "angle " + steepest);
    assertArrayEquals(first, pole.reset(1));
  }

  @Test
  void motorIsOffInTheFirstThreeSteps() {
    var pole = pole(Map.of());
    pole.start(0, 0);
    for (int i = 0; i < 4; i++) {
      pole.step(new double[] {5});
      assertEquals(i < 3 ? 0 : 5, pole.force());
    }
    assertThrows(
        IllegalStateException.class,
        () -> {
          for (int i = 0; i < 1000; i++) {
            pole.step(new double[] {5});
          }
        });
    assertTrue(pole.failed());
  }

  private static OldPole pole(Map<String, String> settings) {
    return new OldPole(new Values(OldPole.PARAMETERS, settings));
  }

  private static void close(Row row, String name, double actual, double tolerance) {
    double expected = row.number(name);
    assertEquals(expected, actual, tolerance * Math.max(1, Math.abs(expected)), () -> name + " of " + row);
  }

  private static List<Row> table(String file) throws IOException {
    List<String> lines = Files.readAllLines(Path.of(System.getProperty("reference.dir"), "pole", file));
    String[] names = lines.getFirst().split(",");
    var rows = new ArrayList<Row>();
    for (String line : lines.subList(1, lines.size())) {
      String[] cells = line.split(",");
      var values = new HashMap<String, String>();
      for (int i = 0; i < names.length; i++) {
        values.put(names[i], cells[i]);
      }
      rows.add(new Row(values));
    }
    return rows;
  }

  private record Row(Map<String, String> values) {
    boolean has(String name) {
      return values.containsKey(name);
    }

    String text(String name) {
      return values.get(name);
    }

    double number(String name) {
      return Double.parseDouble(values.get(name));
    }

    int whole(String name) {
      return Integer.parseInt(values.get(name));
    }
  }
}
