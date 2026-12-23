package reference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import brightwell.gui.drawingplane.DrawingPlane;
import brightwell.tools.Bifurcation;
import brightwell.tools.IsoperiodicPlot;
import brightwell.tools.Peek;
import cholsey.Net;
import isee.brightwell.Axis;
import isee.brightwell.Centrality;
import isee.brightwell.Liapunov;
import isee.brightwell.Monitor;
import isee.brightwell.Parameter;
import isee.brightwell.PeriodMap;
import isee.brightwell.Reading;
import isee.brightwell.Setup;
import isee.brightwell.Stimulus;
import isee.brightwell.Sweep;
import isee.brightwell.Transient;
import isee.cholsey.Genome;
import isee.cholsey.NeuronGene;
import isee.cholsey.NeuronType;
import isee.cholsey.SynapseGene;
import isee.cholsey.Transfer;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Mistakes in the original Brightwell that the new module does not repeat. Each test shows the old and the new
 * result.
 */
class NewBrightwellBugsTest {
  private static PrintStream out;

  @BeforeAll
  static void silence() {
    out = OldTool.silence();
  }

  @AfterAll
  static void restore() {
    System.setOut(out);
  }

  private static Genome single(Transfer transfer, double weight, double kappa) {
    return Genome.of(
        transfer, List.of(NeuronGene.of(NeuronType.OUTPUT).withKappa(kappa)), List.of(SynapseGene.of(0, 0, weight)));
  }

  private static NewBrightwellTest.Case chaos() {
    return NewBrightwellTest.start("chaos", OldTool.net(NewBrightwellTest.chaos(-2.6)), 1);
  }

  /** With a start entered by the user, the tool runs a copy of the network but changes the original. */
  @Test
  void periodPlotIgnoredItsParameters() {
    NewBrightwellTest.Case c = chaos();
    OldTool tool =
        new OldTool(new IsoperiodicPlot(), c.old())
            .enter("bias", "1x,2y")
            .iterations(500, 0)
            .x(-8, 8, 16)
            .y(-8, 8, 16);
    long periods = periods(tool.run());
    assertEquals(1, periods);
    // With a random start it does not copy.
    assertTrue(periods(tool.randomStart().run(new Random(3))) > 1);
    PeriodMap map =
        PeriodMap.calculate(
            c.setup(),
            new Axis(new Parameter.Bias(0), -8, 8, 17),
            new Axis(new Parameter.Bias(1), -8, 8, 17),
            PeriodMap.ALL_NEURONS,
            500,
            9,
            1e-4,
            Monitor.NONE);
    assertTrue(Arrays.stream(map.period()).flatMapToInt(Arrays::stream).distinct().count() > 1);
  }

  private static long periods(List<DrawingPlane> windows) {
    return windows.getFirst().points.stream().mapToInt(NewBrightwellTest::period).distinct().count();
  }

  /** The same mistake: the window of a single neuron shows a neuron of the network that does not run. */
  @Test
  void bifurcationOfOneNeuronWasAFlatLine() {
    NewBrightwellTest.Case c = chaos();
    List<DrawingPlane> windows =
        new OldTool(new Bifurcation(), c.old())
            .enter("bias", "1")
            .enter("plot neurons", "o1")
            .iterations(100, 10)
            .x(-4, 4, 16)
            .run();
    assertEquals(1, NewBrightwellTest.window(windows, "o1").points.stream().mapToDouble(p -> p.y()).distinct().count());
    assertTrue(
        NewBrightwellTest.window(windows, "Bifurcation").points.stream().mapToDouble(p -> p.y()).distinct().count()
            > 50);
  }

  /** "reset" does nothing if the start was entered by the user, because only random starts are remembered. */
  @Test
  void resetDidNotReset() {
    Net net = OldTool.net(single(Transfer.TANH, 2, 0));
    net.getNeuron(0).setActivation(-1);
    var tool = new OldTool(new Bifurcation(), net).enter("bias", "1").iterations(500, 1).x(-1, 1, 16);
    List<DrawingPlane.Point> continued = tool.run().getFirst().points;
    List<DrawingPlane.Point> reset = tool.enter("init act.", "2").run().getFirst().points;
    assertEquals(continued, reset);
    // Coming down from bias 1, the network is still in the upper state at 0. Started at -1 it must be in the lower one.
    assertEquals(0, reset.get(24).x());
    assertTrue(reset.get(24).y() > 0.5);
    var axis = new Axis(new Parameter.Bias(0), -1, 1, 17);
    Setup setup = Setup.of(single(Transfer.TANH, 2, 0)).withStart(0, -1);
    var plot =
        isee.brightwell.Bifurcation.calculate(
            setup, axis, Sweep.RESTART, List.of(Reading.output(0)), 500, 1, Monitor.NONE);
    assertTrue(plot.values()[0][8][0] < -0.5);
  }

  /**
   * The state is carried from one pair of values to the next, also from the top of one column to the bottom of the
   * next. So where two behaviours exist side by side, the picture depends on the order. The new map starts every pair
   * anew.
   */
  @Test
  void periodPlotDependedOnTheOrder() {
    Setup setup =
        Setup.of(
                Genome.of(
                    Transfer.TANH,
                    List.of(NeuronGene.of(NeuronType.OUTPUT), NeuronGene.of(NeuronType.OUTPUT)),
                    // Two neurons that excite each other: both steady or both flipping, depending on the start.
                    List.of(SynapseGene.of(1, 0, 2), SynapseGene.of(0, 1, 2))))
            .withStart(0, 1)
            .withStart(1, 1);
    var random = new Random(4);
    Setup start = NewBrightwellTest.randomStart(setup, random);
    var x = new Axis(new Parameter.Bias(0), -2, 2, 17);
    var y = new Axis(new Parameter.Bias(1), -2, 2, 17);
    PeriodMap map = PeriodMap.calculate(start, x, y, PeriodMap.ALL_NEURONS, 300, 9, 1e-4, Monitor.NONE);
    List<DrawingPlane.Point> old =
        new OldTool(new IsoperiodicPlot(), OldTool.net(setup.genome()))
            .enter("bias", "1x,2y")
            .iterations(300, 0)
            .x(-2, 2, 16)
            .y(-2, 2, 16)
            .randomStart()
            .run(new Random(4))
            .getFirst()
            .points;
    int different = 0;
    for (int i = 0; i < old.size(); i++) {
      different += NewBrightwellTest.period(old.get(i)) == map.period()[i % 16][i / 16] ? 0 : 1;
    }
    assertTrue(different > 0 && different < 128, "different: " + different + " of " + old.size());
  }

  /** A random start also replaces the levels, so the old program analysed another network than the one loaded. */
  @Test
  void randomStartChangedDynamicNetworks() throws Exception {
    Net net = NetworkReferenceTest.build(TestData.networks().get(3));
    double before = Networks.synapses(net).getFirst().strength();
    net.randomInitActivity();
    assertNotEquals(before, Networks.synapses(net).getFirst().strength());
    Setup setup = Setup.of(NewNetworkTest.genome(net));
    assertEquals(setup.genome(), setup.withRandomStart(1).genome());
  }

  /** Bug 4. At a steady state the exponent is the logarithm of the slope, which is known. */
  @Test
  void liapunovExponentOfTanhWasWrong() {
    Setup setup = Setup.of(single(Transfer.TANH, 2, 0)).withStart(0, 1.9150080481545608);
    double y = 1.9150080481545608 / 2;
    double expected = Math.log(2 * (1 - y * y));
    assertEquals(expected, Liapunov.calculate(setup, 0, 100)[0], 1e-9);
    assertEquals(-1.794, expected, 0.001);
    // Called chaotic, although the network stands still.
    assertTrue(NewBrightwellTest.oldExponents(OldTool.net(setup), 100)[0] > 1);
  }

  /** Two synapses between the same neurons add up when the network runs. The old exponent knows only the first. */
  @Test
  void liapunovExponentMissedParallelSynapses() {
    NeuronGene n = NeuronGene.of(NeuronType.OUTPUT);
    Genome genome =
        Genome.of(Transfer.SIGMOID, List.of(n), List.of(SynapseGene.of(0, 0, 1), SynapseGene.of(0, 0, -3)));
    Setup one = Setup.of(single(Transfer.SIGMOID, -2, 0));
    double[] expected = Liapunov.calculate(one, 0, 100);
    assertArrayEquals(expected, Liapunov.calculate(Setup.of(genome), 0, 100), 1e-12);
    assertArrayEquals(expected, NewBrightwellTest.oldExponents(OldTool.net(one), 100), 1e-12);
    assertEquals(
        expected[0] - Math.log(2), NewBrightwellTest.oldExponents(OldTool.net(Setup.of(genome)), 100)[0], 1e-9);
  }

  /** Each input counts as a direction that vanishes, with the exponent -13.8, which says nothing about the network. */
  @Test
  void inputsHadAnExponent() {
    NeuronGene n = NeuronGene.of(NeuronType.OUTPUT).withKappa(0.5);
    Genome genome =
        Genome.of(Transfer.SIGMOID, List.of(NeuronGene.of(NeuronType.INPUT), n), List.of(SynapseGene.of(0, 1, 1)));
    double[] old = NewBrightwellTest.oldExponents(OldTool.net(Setup.of(genome)), 1000);
    assertEquals(2, old.length);
    assertEquals(Math.log(1e-6), old[1], 0.02);
    assertArrayEquals(new double[] {Math.log(0.5)}, Liapunov.calculate(Setup.of(genome), 0, 1000), 1e-12);
  }

  /**
   * The old search goes deep first and keeps the first length it finds. It stops at the first neuron it looks for, so
   * that one and all behind it count as out of reach.
   */
  @Test
  void closenessWasNotTheShortestDistance() {
    // 0 -> 1 -> 2 -> 0: every neuron has the same position.
    Genome ring = graph(3, 0, 1, 1, 2, 2, 0);
    assertArrayEquals(new double[] {1, 1, 1}, Centrality.of(ring).closeness());
    // Out of reach is 9. Sums: 9 + 9, 9 + 1, 9 + 9.
    assertArrayEquals(
        new double[] {10 / 18.0, 1, 10 / 18.0}, OldCentrality.of(OldTool.net(ring), "Closeness"), 1e-15);

    // Neurons 0 and 1 reach the others but not each other. 2 is next to them, 3 also directly, 4 only over 3.
    Genome detour = graph(5, 0, 2, 0, 3, 2, 3, 3, 4, 1, 2);
    double[] now = Centrality.of(detour).closeness();
    double[] old = OldCentrality.of(OldTool.net(detour), "Closeness");
    // From 0: 25 + 1 + 1 + 2 = 29, but the old code finds 3 over 2: 25 + 1 + 2 + 3 = 31. From 1: 25 + 1 + 2 + 3 = 31.
    assertEquals(29 / 31.0, now[1] / now[0], 1e-15);
    assertEquals(1, old[1] / old[0], 1e-15);
  }

  /** A neuron that is reached on two equally short paths is counted twice. */
  @Test
  void betweennessCountedNeuronsTwice() {
    Genome diamond = graph(6, 0, 1, 0, 2, 1, 3, 2, 3, 3, 4, 4, 5);
    // Paths over 4: from 0, 1, 2 and 3 to 5. Over 3: from 0, 1, 2 to 4 and 5.
    assertArrayEquals(
        new double[] {0, 1.5 / 6, 1.5 / 6, 1, 4 / 6.0, 0}, Centrality.of(diamond).betweenness(), 1e-15);
    // The two paths from 0 over 3 count four times.
    assertArrayEquals(
        new double[] {0, 1.5 / 8, 1.5 / 8, 1, 4 / 8.0, 0},
        OldCentrality.of(OldTool.net(diamond), "Betweenness"),
        1e-15);
  }

  private static Genome graph(int size, int... pairs) {
    var synapses = new ArrayList<SynapseGene>();
    for (int i = 0; i < pairs.length; i += 2) {
      synapses.add(SynapseGene.of(pairs[i], pairs[i + 1], 1));
    }
    return Genome.of(Transfer.TANH, Collections.nCopies(size, NeuronGene.of(NeuronType.HIDDEN)), synapses);
  }

  /** An activation that has grown to infinity was a steady state, because NaN is not larger than the tolerance. */
  @Test
  void infinityWasASteadyState() {
    Genome genome = single(Transfer.TANH, 0, 2);
    var x = new Axis(new Parameter.Bias(0), 1, 2, 2);
    var y = new Axis(new Parameter.Weight(0), 0, 1, 2);
    OldTool tool =
        new OldTool(new IsoperiodicPlot(), OldTool.net(genome))
            .enter("bias", "1x")
            .enter("weight", "1-1y")
            .iterations(1200, 0)
            .x(1, 2, 1)
            .y(0, 1, 1)
            .randomStart();
    assertEquals(1, NewBrightwellTest.period(tool.run(new Random(1)).getFirst().points.getFirst()));
    PeriodMap map =
        PeriodMap.calculate(Setup.of(genome), x, y, PeriodMap.ALL_NEURONS, 1200, 9, 1e-4, Monitor.NONE);
    assertEquals(0, map.period()[0][0]);
  }

  /** The exponents are written without a space between them, so the file cannot be read back. */
  @Test
  void bifurcationFileRanNumbersTogether(@TempDir Path folder) throws Exception {
    NewBrightwellTest.Case c = chaos();
    Path file = folder.resolve("old.txt");
    new OldTool(new Bifurcation(), c.old())
        .enter("bias", "1")
        .enter("to file", true)
        .enter("file name", file.toString())
        .enter("liapunov", true)
        .iterations(10, 1)
        .x(-4, 4, 2)
        .run();
    List<String> lines = Files.readAllLines(file);
    assertEquals(5, lines.size());
    // The parameter, the average and two exponents would be 4.
    assertEquals(2, lines.get(1).trim().split(" ").length);

    var now = new StringBuilder();
    Liapunov.calculate(
            c.setup(), new Axis(new Parameter.Bias(0), -4, 4, 3), Sweep.RESTART, 0, 10, Monitor.NONE)
        .writeCsv(now);
    assertEquals(3, now.toString().split("\n")[1].split(",").length);
  }

  /** A ramp of one step divides 0 by 0, and all activations are NaN from then on. */
  @Test
  void shortRampWasNotANumber() {
    Genome genome = single(Transfer.TANH, 1, 0.5);
    var peek = new Peek();
    List<DrawingPlane> windows =
        new OldTool(peek, OldTool.net(genome))
            .enter("mode", "1")
            .enter("pre steps", 5)
            .enter("peek steps", 1)
            .enter("post steps", 5)
            .enter("neuron", "0")
            .run();
    assertTrue(windows.getFirst().points.stream().anyMatch(p -> Double.isNaN(p.y())));
    Stimulus ramp = Stimulus.ramp(new Parameter.Activation(0), -1, 1, 5, 1, 5);
    double[] values = Transient.calculate(Setup.of(genome), List.of(Reading.output(0)), ramp).values()[0];
    assertTrue(Arrays.stream(values).allMatch(Double::isFinite));
  }
}
