package nmode.brightwell;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.SynapseType;
import nmode.cholsey.Transfer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** What all tools have in common: cores, progress, cancelling, CSV. */
class GridTest {
  private static final Axis BIAS = new Axis(new Parameter.Bias(0), -4, 0, 33);
  private static final Axis FIRST = new Axis(new Parameter.Activation(0), -9, 9, 25);
  private static final Axis SECOND = new Axis(new Parameter.Activation(1), -9, 9, 17);

  /** Everything as text, so that every digit counts. */
  private static String all() throws IOException {
    Setup setup = Setup.of(Examples.chaos(-2.6));
    var out = new StringBuilder();
    var readings = List.of(Reading.meanOutput(), Reading.output(1));
    for (Sweep sweep : Sweep.values()) {
      Bifurcation.calculate(setup, BIAS, sweep, readings, 100, 20, Monitor.NONE).writeCsv(out);
      Liapunov.calculate(setup, BIAS, sweep, 10, 100, Monitor.NONE).writeCsv(out);
    }
    PeriodMap.calculate(setup, BIAS, SECOND, PeriodMap.ALL_NEURONS, 100, 9, 1e-4, Monitor.NONE).writeCsv(out);
    Basins.calculate(setup, FIRST, SECOND, 100, 9, 1e-4, Monitor.NONE).writeCsv(out);
    return out.toString();
  }

  @Test
  void resultsDoNotDependOnTheNumberOfCores() throws Exception {
    try (var one = new ForkJoinPool(1); var many = new ForkJoinPool(8)) {
      String expected = one.submit(GridTest::all).get();
      for (int i = 0; i < 5; i++) {
        assertEquals(expected, many.submit(GridTest::all).get());
      }
    }
  }

  @Test
  void progressRisesToOne() {
    for (Sweep sweep : List.of(Sweep.RESTART, Sweep.UPWARDS)) {
      var seen = Collections.synchronizedList(new ArrayList<Double>());
      var monitor =
          new Monitor() {
            @Override
            public void progress(double fraction) {
              seen.add(fraction);
            }
          };
      Liapunov.calculate(Setup.of(Examples.chaos(0)), BIAS, sweep, 1, 1, monitor);
      assertEquals(33, seen.size());
      assertEquals(seen.stream().sorted().toList(), seen);
      assertEquals(1, seen.getLast());
    }
  }

  @Test
  void cancellingStopsEarly() {
    var parts = new AtomicInteger();
    var monitor =
        new Monitor() {
          @Override
          public void progress(double fraction) {
            parts.incrementAndGet();
          }

          @Override
          public boolean cancelled() {
            return parts.get() >= 3;
          }
        };
    var axis = new Axis(new Parameter.Bias(0), -4, 0, 5000);
    assertThrows(
        CancellationException.class,
        () -> Liapunov.calculate(Setup.of(Examples.chaos(0)), axis, Sweep.RESTART, 1, 1, monitor));
    assertTrue(parts.get() < 1000, "parts: " + parts);
  }

  @Test
  void axisHasBothEnds() {
    var axis = new Axis(new Parameter.Bias(0), -0.1, 0.7, 9);
    assertEquals(-0.1, axis.value(0));
    assertEquals(0.3, axis.value(4), 1e-15);
    assertEquals(0.7, axis.value(8));
    assertEquals(3, axis.coarse(4).count());
    assertEquals(axis.value(4), axis.coarse(4).value(1), 1e-15);
    assertEquals(5, new Axis(new Parameter.Bias(0), 5, 9, 1).value(0));
    assertThrows(IllegalArgumentException.class, () -> new Axis(new Parameter.Bias(0), 0, 1, 0));
    assertThrows(IllegalArgumentException.class, () -> new Axis(new Parameter.Bias(0), 0, Double.NaN, 5));
  }

  @Test
  void constantInputsAreInputs() {
    Genome genome =
        Genome.of(
            Transfer.TANH,
            List.of(
                NeuronGene.of(NeuronType.OUTPUT),
                NeuronGene.of(NeuronType.INPUT).withBias(0.1),
                NeuronGene.of(NeuronType.INPUT)),
            List.of(SynapseGene.of(1, 0, 2), SynapseGene.of(2, 0, -1)));
    Setup setup = Setup.of(genome).withInputs(0.5, 0.3);
    var run = Transient.calculate(setup, List.of(Reading.activation(0)), 3);
    assertArrayEquals(new double[] {0, 0.9, 0.9, 0.9}, run.values()[0], 1e-15);
    // An input as the varied parameter, and its bias, both effective at once.
    var input = new Axis(new Parameter.Activation(1), 0, 1, 2);
    var output = List.of(Reading.activation(0));
    assertEquals(1.9, first(Bifurcation.calculate(setup, input, Sweep.RESTART, output, 0, 1, Monitor.NONE)), 1e-15);
    var bias = new Axis(new Parameter.Bias(1), 0, 1, 2);
    assertEquals(2.7, first(Bifurcation.calculate(setup, bias, Sweep.RESTART, output, 0, 1, Monitor.NONE)), 1e-15);
    assertThrows(IllegalArgumentException.class, () -> setup.withInputs(1));
    assertEquals(0.5, setup.withRandomStart(1).start().get(1));
  }

  private static double first(Bifurcation b) {
    return b.values()[0][1][0];
  }

  @Test
  void severalWeightsTogether() {
    var both = new Parameter.Together(List.of(new Parameter.Weight(0), new Parameter.Weight(2)));
    Setup setup = Setup.of(Examples.chaos(1));
    var readings = List.of(Reading.weight(0), Reading.weight(1), Reading.weight(2));
    var plot =
        Bifurcation.calculate(setup, new Axis(both, 5, 6, 2), Sweep.RESTART, readings, 0, 1, Monitor.NONE);
    assertEquals(6, plot.values()[0][1][0]);
    assertEquals(6, plot.values()[1][1][0]);
    assertEquals(6, plot.values()[2][1][0]);
    assertEquals(5, plot.values()[2][0][0]);
  }

  @Test
  void dynamicSynapsesAndLearningRules() {
    NeuronGene n = NeuronGene.of(NeuronType.OUTPUT).withLevels(2, 1.5).withBias(0.2);
    var genome =
        new Genome(
            Transfer.TANH,
            SynapseMode.DYNAMIC,
            null,
            List.of(),
            List.of(n),
            List.of(SynapseGene.of(0, 0, 0).withType(SynapseType.EXCITATORY)));
    double a = Examples.root(x -> 0.2 + 3 * Math.tanh(x) - x, 0.1, 9);
    double slope = Math.log(3 * (1 - Math.tanh(a) * Math.tanh(a)));
    assertEquals(slope, Liapunov.calculate(Setup.of(genome), 100, 10)[0], 1e-12);
    // The empty rule removes all weights after the first step. Every column starts with the levels of the genome again.
    Setup learning = Setup.of(genome.withLearningRule("__Emtpy")).withStart(0, 1);
    var plot =
        Bifurcation.calculate(
            learning,
            new Axis(new Parameter.Bias(0), 0, 1, 5),
            Sweep.RESTART,
            List.of(Reading.activation(0), Reading.transmitter(0)),
            0,
            2,
            Monitor.NONE);
    for (int c = 0; c < 5; c++) {
      assertEquals(c * 0.25 + 3 * Math.tanh(1), plot.values()[0][c][0], 1e-14);
      assertEquals(c * 0.25, plot.values()[0][c][1]);
      assertEquals(0, plot.values()[1][c][0]);
    }
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Liapunov.calculate(
                learning, new Axis(new Parameter.Weight(0), 0, 1, 2), Sweep.RESTART, 1, 1, Monitor.NONE));
  }

  @Test
  void stimulusHasTheRightShape() {
    var p = new Parameter.Activation(0);
    assertArrayEquals(new double[] {0, 0, 1, 1, 1, 0}, Stimulus.pulse(p, 0, 1, 2, 3, 1).values());
    assertArrayEquals(
        new double[] {-1, -1, 0, 1, 1, 1, 0, -1}, Stimulus.ramp(p, -1, 1, 1, 6, 1).values(), 1e-15);
    assertArrayEquals(new double[] {5}, Stimulus.ramp(p, 5, 7, 0, 1, 0).values());
    for (double v : Stimulus.noise(p, 2, 3, 0, 100, 0, 1).values()) {
      assertTrue(v >= 2 && v < 3);
    }
  }

  @Test
  void csvReadsBackExactly() throws IOException {
    var run = Transient.calculate(Setup.of(Examples.chaos(-2)), List.of(Reading.output(0), Reading.output(1)), 5);
    var out = new StringBuilder();
    run.writeCsv(out);
    String[] lines = out.toString().split("\n");
    assertEquals("step,output 0,output 1", lines[0]);
    assertEquals(7, lines.length);
    for (int t = 0; t <= 5; t++) {
      String[] cells = lines[t + 1].split(",");
      assertEquals(run.values()[0][t], Double.parseDouble(cells[1]));
      assertEquals(run.values()[1][t], Double.parseDouble(cells[2]));
    }
    out.setLength(0);
    ReturnMap.of("a", "b", new double[] {1, 2, 3}, new double[] {4, 5, 6}, 1).writeCsv(out);
    assertEquals("a,b after 1 steps\n1.0,5.0\n2.0,6.0\n", out.toString());
    out.setLength(0);
    Centrality.of(Examples.chaos(0)).writeCsv(out);
    assertTrue(out.toString().startsWith("neuron,in,out,degree,closeness,betweenness\n0,1.0,1.0,1.0,1.0,0.0\n"));
  }
}
