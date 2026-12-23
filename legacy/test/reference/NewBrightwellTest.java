package reference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import brightwell.gui.drawingplane.DrawingPlane;
import brightwell.tools.FiringPattern;
import brightwell.tools.IsoperiodicPlot;
import brightwell.tools.Peek;
import brightwell.tools.PoincareMap;
import brightwell.tools.SingleNeuronAttractor;
import brightwell.tools.TransientPlot;
import cholsey.Net;
import isee.brightwell.Axis;
import isee.brightwell.Bifurcation;
import isee.brightwell.Centrality;
import isee.brightwell.Liapunov;
import isee.brightwell.Monitor;
import isee.brightwell.Parameter;
import isee.brightwell.PeriodMap;
import isee.brightwell.Reading;
import isee.brightwell.ReturnMap;
import isee.brightwell.Setup;
import isee.brightwell.Stimulus;
import isee.brightwell.Sweep;
import isee.brightwell.Transient;
import isee.cholsey.Genome;
import isee.cholsey.NeuronGene;
import isee.cholsey.NeuronType;
import isee.cholsey.SynapseGene;
import isee.cholsey.SynapseMode;
import isee.cholsey.Transfer;
import java.awt.Color;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The new analysis beside the original tools of Brightwell, which run as they are, only without a window. Networks: all
 * 40 of the reference data and the chaotic one of two neurons, with constant inputs. Numbers must be equal to the last
 * digit.
 */
class NewBrightwellTest {
  private static PrintStream out;

  /** The first and last value are exact and all steps are powers of 2, so both ways to calculate x give the same. */
  private static final int COLUMNS = 32;

  record Case(String name, Net old, Setup setup, int neuron) {
    Genome genome() {
      return setup.genome();
    }

    boolean dynamic() {
      return genome().synapseMode() == SynapseMode.DYNAMIC;
    }
  }

  @BeforeAll
  static void silence() {
    out = OldTool.silence();
  }

  @AfterAll
  static void restore() {
    System.setOut(out);
  }

  static Genome chaos(double bias1) {
    return Genome.of(
        Transfer.SIGMOID,
        List.of(NeuronGene.of(NeuronType.OUTPUT).withBias(bias1), NeuronGene.of(NeuronType.OUTPUT).withBias(3)),
        List.of(SynapseGene.of(0, 0, -20), SynapseGene.of(1, 0, 6), SynapseGene.of(0, 1, -6)));
  }

  static List<Case> cases() throws Exception {
    var cases = new ArrayList<Case>();
    cases.add(start("chaos", OldTool.net(chaos(-2.6)), 1));
    for (var folder : TestData.networks()) {
      cases.add(start(folder.getFileName().toString(), NetworkReferenceTest.build(folder), cases.size()));
    }
    return cases;
  }

  static Case start(String name, Net net, int seed) {
    var random = new Random(seed);
    Setup setup = Setup.of(NewNetworkTest.genome(net));
    int neuron = -1;
    for (int i = 0; i < net.size(); i++) {
      double activation = 2 * random.nextDouble() - 1;
      net.getNeuron(i).setActivation(activation);
      setup = setup.withStart(i, activation);
      if (neuron < 0 && setup.genome().neurons().get(i).type() == NeuronType.OUTPUT) {
        neuron = i;
      }
    }
    return new Case(name, net, setup, neuron);
  }

  static DrawingPlane window(List<DrawingPlane> windows, String title) {
    return windows.stream()
        .filter(w -> w.title.trim().equals(title))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no window " + title));
  }

  /** The old plot begins with the state after the first step, the new one with the start. */
  @Test
  void transientPlotAndFiringPattern() throws Exception {
    int moving = 0;
    for (Case c : cases()) {
      int size = c.genome().neurons().size();
      var readings = new ArrayList<Reading>();
      readings.add(Reading.meanOutput());
      for (int i = 0; i < size; i++) {
        readings.add(Reading.output(i));
      }
      double[][] values = Transient.calculate(c.setup, readings, 101).values();

      List<DrawingPlane> firing = new OldTool(new FiringPattern(), c.old).iterations(100, 0).run();
      compareLines(window(firing, "Firing Pattern").lines, values[0], c.name);
      for (int i = 0; i < size; i++) {
        List<DrawingPlane> plot =
            new OldTool(new TransientPlot(), c.old).enter("neurons", "" + (i + 1)).iterations(100, 0).run();
        compareLines(window(plot, "TransientPlot").lines, values[i + 1], c.name + " neuron " + i);
      }
      moving += values[0][101] == values[0][100] ? 0 : 1;
    }
    assertTrue(moving >= 10, "moving: " + moving);
  }

  private static void compareLines(List<DrawingPlane.Line> lines, double[] values, String name) {
    assertEquals(100, lines.size());
    for (var line : lines) {
      assertEquals(line.y0(), values[(int) line.x0() + 1], name);
      assertEquals(line.y1(), values[(int) line.x1() + 1], name);
    }
  }

  @Test
  void answerToAPulse() throws Exception {
    for (Case c : cases()) {
      int neuron = 0;
      var parameter = new Parameter.Activation(neuron);
      var random = new Random(5);
      double[] noise = Stimulus.pulse(parameter, -0.3, 0.9, 10, 25, 7).values();
      for (int i = 10; i < 35; i++) {
        noise[i] = random.nextFloat() * (0.9 - -0.3) + -0.3;
      }
      List<Stimulus> all =
          List.of(
              Stimulus.pulse(parameter, -0.3, 0.9, 10, 25, 7),
              Stimulus.ramp(parameter, -0.3, 0.9, 10, 25, 7),
              new Stimulus(parameter, noise));
      for (int mode = 0; mode < 3; mode++) {
        var peek = new Peek();
        Old.set(peek, "random", new Random(5));
        List<DrawingPlane> windows =
            new OldTool(peek, c.old)
                .enter("mode", "" + mode)
                .enter("peek min", -0.3)
                .enter("peek max", 0.9)
                .enter("pre steps", 10)
                .enter("peek steps", 25)
                .enter("post steps", 7)
                // Here the old tool counts from 0, everywhere else from 1.
                .enter("neuron", "" + neuron)
                .run();
        for (int i = 0; i < c.genome().neurons().size(); i++) {
          double[] values = Transient.calculate(c.setup, List.of(Reading.output(i)), all.get(mode)).values()[0];
          String title = "Neuron " + (i + 1) + " (";
          var window = windows.stream().filter(w -> w.title.startsWith(title)).findFirst().orElseThrow();
          var points = window.points.stream().filter(p -> p.color() == Color.black).toList();
          assertEquals(41, points.size());
          for (var p : points) {
            assertEquals(p.y(), values[(int) p.x() + 1], c.name + " mode " + mode + " neuron " + i);
          }
        }
      }
    }
  }

  /** The old tool goes up and then down. It leaves out the last value of each direction. */
  @Test
  void bifurcationOfABias() throws Exception {
    int moving = 0;
    for (Case c : cases()) {
      List<DrawingPlane> windows =
          new OldTool(new brightwell.tools.Bifurcation(), c.old)
              .enter("bias", "" + (c.neuron + 1))
              .iterations(60, 10)
              .x(-4, 4, COLUMNS)
              .run();
      var axis = new Axis(new Parameter.Bias(c.neuron), -4, 4, COLUMNS + 1);
      if (c.dynamic()) {
        for (int i = 0; i < c.genome().neurons().size(); i++) {
          compare(windows, "Bifurcation Diagram  (Neuron " + i + " )", c, axis, Reading.output(i));
          compare(windows, "Transmitter Level  Neuron " + i, c, axis, Reading.transmitter(i));
          compare(windows, "Receptor Level Neuron " + i, c, axis, Reading.receptor(i));
        }
        for (int s = 0; s < c.genome().synapses().size(); s++) {
          SynapseGene g = c.genome().synapses().get(s);
          compare(windows, "Synapse " + g.source() + " -> " + g.target(), c, axis, Reading.weight(s));
        }
      } else {
        double[][] values = compare(windows, "Bifurcation", c, axis, Reading.meanOutput());
        moving += Arrays.stream(values).anyMatch(v -> Math.abs(v[8] - v[9]) > 0.01) ? 1 : 0;
      }
    }
    assertTrue(moving >= 10, "moving: " + moving);
  }

  @Test
  void bifurcationOfAWeight() throws Exception {
    for (Case c : cases()) {
      if (!c.dynamic() && !c.genome().synapses().isEmpty()) {
        SynapseGene g = c.genome().synapses().getFirst();
        List<DrawingPlane> windows =
            new OldTool(new brightwell.tools.Bifurcation(), c.old)
                .enter("weight", (g.target() + 1) + "-" + (g.source() + 1))
                .iterations(60, 10)
                .x(-4, 4, COLUMNS)
                .run();
        var axis = new Axis(new Parameter.Weight(0), -4, 4, COLUMNS + 1);
        compare(windows, "Bifurcation", c, axis, Reading.meanOutput());
      }
    }
  }

  private static double[][] compare(
      List<DrawingPlane> windows, String title, Case c, Axis axis, Reading reading) {
    List<DrawingPlane.Point> points = window(windows, title).points;
    double[][] up = values(c.setup, axis, Sweep.UPWARDS, reading);
    double[][] down = values(c.setup, axis, Sweep.DOWNWARDS, reading);
    assertEquals(2 * COLUMNS * 10, points.size());
    for (int i = 0; i < COLUMNS; i++) {
      for (int t = 0; t < 10; t++) {
        String where = c.name + " " + title + " column " + i + " step " + t;
        DrawingPlane.Point p = points.get(i * 10 + t);
        assertEquals(axis.value(i), p.x());
        assertEquals(p.y(), up[i][t], where + " up");
        p = points.get((COLUMNS + i) * 10 + t);
        assertEquals(axis.value(COLUMNS - i), p.x());
        assertEquals(p.y(), down[COLUMNS - i][t], where + " down");
      }
    }
    return up;
  }

  private static double[][] values(Setup setup, Axis axis, Sweep sweep, Reading reading) {
    return Bifurcation.calculate(setup, axis, sweep, List.of(reading), 60, 10, Monitor.NONE).values()[0];
  }

  /** The old "reset" goes back to the first random start, so each value of the parameter starts there. */
  @Test
  void bifurcationWithRestart() throws Exception {
    for (Case c : cases()) {
      if (!c.dynamic()) {
        List<DrawingPlane> windows = restarting(c, true);
        Setup setup = randomStart(c.setup, new Random(9));
        var axis = new Axis(new Parameter.Bias(c.neuron), -4, 4, COLUMNS + 1);
        double[][] values = values(setup, axis, Sweep.RESTART, Reading.meanOutput());
        List<DrawingPlane.Point> points = window(windows, "Bifurcation").points;
        for (int i = 0; i < COLUMNS; i++) {
          for (int t = 0; t < 10; t++) {
            assertEquals(points.get(i * 10 + t).y(), values[i][t], c.name);
            assertEquals(points.get((COLUMNS + i) * 10 + t).y(), values[COLUMNS - i][t], c.name);
          }
        }
      }
    }
  }

  /** The plot of a single neuron works only with a random start, see {@code NewBrightwellBugsTest}. */
  @Test
  void bifurcationOfOneNeuron() throws Exception {
    for (Case c : cases()) {
      if (!c.dynamic()) {
        List<DrawingPlane.Point> points =
            window(
                    new OldTool(new brightwell.tools.Bifurcation(), c.old)
                        .enter("bias", "" + (c.neuron + 1))
                        .enter("plot neurons", "o1")
                        .iterations(60, 10)
                        .x(-4, 4, COLUMNS)
                        .randomStart()
                        .run(new Random(9)),
                    "o1")
                .points;
        var axis = new Axis(new Parameter.Bias(c.neuron), -4, 4, COLUMNS + 1);
        var random = new Random(9);
        Reading output = Reading.output(c.neuron);
        double[][] up = values(randomStart(c.setup, random), axis, Sweep.UPWARDS, output);
        double[][] down = values(randomStart(c.setup, random), axis, Sweep.DOWNWARDS, output);
        for (int i = 0; i < COLUMNS; i++) {
          for (int t = 0; t < 10; t++) {
            assertEquals(points.get(i * 10 + t).y(), up[i][t], c.name);
            assertEquals(points.get((COLUMNS + i) * 10 + t).y(), down[COLUMNS - i][t], c.name);
          }
        }
      }
    }
  }

  /** What Net.randomInitActivity does. It also replaces the levels, which are the weights of dynamic synapses. */
  static Setup randomStart(Setup setup, Random random) {
    var neurons = new ArrayList<>(setup.genome().neurons());
    var start = new ArrayList<>(setup.start());
    for (int i = 0; i < neurons.size(); i++) {
      if (neurons.get(i).type() != NeuronType.INPUT) {
        start.set(i, random.nextDouble() * 2 - 1);
        double receptor = random.nextDouble() * 0.5;
        double transmitter = random.nextDouble() * 0.5;
        neurons.set(i, neurons.get(i).withLevels(transmitter, receptor));
      }
    }
    return new Setup(setup.genome().with(neurons, setup.genome().synapses()), start);
  }

  static List<DrawingPlane> restarting(Case c, boolean random) {
    var tool =
        new OldTool(new brightwell.tools.Bifurcation(), c.old)
            .enter("bias", "" + (c.neuron + 1))
            .enter("init act.", "2")
            .iterations(60, 10)
            .x(-4, 4, COLUMNS);
    return random ? tool.randomStart().run(new Random(9)) : tool.run();
  }

  /**
   * Each pair of values in a run of its own, because the old tool carries the state from one pair to the next, and with
   * a random start, because otherwise it ignores the parameters, see {@code NewBrightwellBugsTest}.
   */
  @Test
  void periodOfEachPairOfValues() throws Exception {
    int[] found = new int[10];
    for (Case c : cases()) {
      Parameter second = c.dynamic() ? new Parameter.Bias(c.genome().neurons().size() - 1) : new Parameter.Weight(0);
      if (c.dynamic() || !c.genome().synapses().isEmpty()) {
        var x = new Axis(new Parameter.Bias(c.neuron), -4, 4, 9);
        var y = new Axis(second, -6, 6, 7);
        Setup setup = randomStart(c.setup, new Random(9));
        PeriodMap all = PeriodMap.calculate(setup, x, y, PeriodMap.ALL_NEURONS, 200, 9, 1e-4, Monitor.NONE);
        PeriodMap one = PeriodMap.calculate(setup, x, y, c.neuron, 200, 9, 1e-4, Monitor.NONE);
        OldTool oldAll = enterPair(new OldTool(new IsoperiodicPlot(), c.old), c);
        OldTool oldOne =
            enterPair(new OldTool(new SingleNeuronAttractor(), c.old), c).enter("plot neuron", c.neuron + 1);
        for (int row = 0; row < y.count(); row++) {
          for (int column = 0; column < x.count(); column++) {
            String where = c.name + " " + x.value(column) + ", " + y.value(row);
            for (OldTool tool : List.of(oldAll, oldOne)) {
              tool.x(x.value(column), x.value(column) + 1, 1).y(y.value(row), y.value(row) + 1, 1);
            }
            int oldAllPeriod = period(oldAll.run(new Random(9)).getFirst().points.getFirst());
            assertEquals(oldAllPeriod, all.period()[row][column], where);
            int oldOnePeriod = period(oldOne.run(new Random(9)).getFirst().points.getFirst());
            assertEquals(oldOnePeriod, one.period()[row][column], where);
            found[all.period()[row][column]]++;
          }
        }
      }
    }
    assertTrue(found[0] > 50 && found[1] > 50 && found[2] > 50, () -> "periods found: " + Arrays.toString(found));
  }

  static OldTool enterPair(OldTool tool, Case c) {
    tool.iterations(200, 0).randomStart();
    if (c.dynamic()) {
      return tool.enter("bias", (c.neuron + 1) + "x," + c.genome().neurons().size() + "y");
    }
    SynapseGene g = c.genome().synapses().getFirst();
    return tool.enter("bias", (c.neuron + 1) + "x").enter("weight", (g.target() + 1) + "-" + (g.source() + 1) + "y");
  }

  /** The old tools draw the period as a colour. The tenth colour means that none was found. */
  static int period(DrawingPlane.Point point) {
    Color[] colors = (Color[]) OldTool.get(new IsoperiodicPlot(), "COLOR_ARRAY");
    return (IntStream.range(0, 10).filter(i -> colors[i] == point.color()).findFirst().orElseThrow() + 1) % 10;
  }

  @Test
  void returnMap() throws Exception {
    for (Case c : cases()) {
      var average = new OldTool(new PoincareMap(), c.old).iterations(50, 0).stopAfter(200).run().getFirst();
      var map = ReturnMap.calculate(c.setup, Reading.meanOutput(), Reading.meanOutput(), 1, 50, 200);
      compare(average.points, map, c.name);

      // The selection is not a return map: both outputs are from the same step.
      int other = c.genome().neurons().size() - 1;
      var pair =
          new OldTool(new PoincareMap(), c.old)
              .enter("projection", "1")
              .enter("selection", (c.neuron + 1) + "-" + (other + 1))
              .iterations(50, 0)
              .stopAfter(200)
              .run()
              .getFirst();
      map = ReturnMap.calculate(c.setup, Reading.output(c.neuron), Reading.output(other), 0, 51, 200);
      compare(pair.points, map, c.name);
    }
  }

  private static void compare(List<DrawingPlane.Point> points, ReturnMap map, String name) {
    assertEquals(200, points.size());
    for (int i = 0; i < 200; i++) {
      assertEquals(points.get(i).x(), map.x()[i], name);
      assertEquals(points.get(i).y(), map.y()[i], name);
    }
  }

  /**
   * The old calculation takes the slope of tanh from a wrong formula (bug 4) and gives inputs an exponent of their own.
   * So it gets the same network in a form where both do not matter: the sigmoid instead of tanh, and the constant
   * inputs added to the biases. That changes no exponent.
   */
  @Test
  void liapunovExponents() throws Exception {
    int full = 0;
    int partly = 0;
    int positive = 0;
    for (Case c : cases()) {
      if (c.dynamic()) {
        continue;
      }
      Setup same = withoutInputs(c.setup);
      boolean lost = Arrays.stream(Liapunov.calculate(same, 0, 1000)).anyMatch(e -> e < -9);
      // If a direction was lost, it is arbitrary how to go on. That changes the first steps, so the average differs by
      // some constant / steps. Shown by the larger number of steps.
      int steps = lost ? 2000 : 1000;
      double tolerance = lost ? 40.0 / steps : 1e-9;
      double[] expected = oldExponents(OldTool.net(same), steps);
      double[] exponents = Liapunov.calculate(same, 0, steps);
      double[] original = Liapunov.calculate(c.setup, 0, steps);
      assertEquals(expected.length, original.length);
      for (int i = 0; i < expected.length; i++) {
        if (exponents[i] > -5) {
          String where = c.name + " exponent " + i + " of " + Arrays.toString(exponents);
          assertEquals(expected[i], exponents[i], tolerance, where);
          if (exponents[0] < 0) {
            // In chaos the two forms of the network drift apart by rounding.
            assertEquals(exponents[i], original[i], tolerance, where);
          }
        }
      }
      full += lost ? 0 : 1;
      partly += lost ? 1 : 0;
      positive += exponents[0] > 0.01 ? 1 : 0;
    }
    assertTrue(
        full >= 5 && partly >= 5 && positive >= 2,
        "complete: " + full + ", with lost directions: " + partly + ", chaotic: " + positive);
  }

  /** Largest first. */
  static double[] oldExponents(Net net, int steps) {
    var old = new brightwell.util.Liapunov(net);
    for (int t = 0; t < steps; t++) {
      old.calculate(t);
      net.process();
    }
    return Arrays.stream(old.getLiapunovExponents()).map(e -> -e).sorted().map(e -> -e).toArray();
  }

  /** tanh(a) = 2 * sigmoid(2 * a) - 1, so doubled activations and changed weights and biases give the same motion. */
  private static Setup withoutInputs(Setup setup) {
    Genome genome = setup.genome();
    boolean tanh = genome.transfer() == Transfer.TANH;
    var neurons = new ArrayList<NeuronGene>();
    var start = new ArrayList<Double>();
    int inputs = genome.count(NeuronType.INPUT);
    double[] bias = genome.neurons().stream().mapToDouble(NeuronGene::bias).toArray();
    var synapses = new ArrayList<SynapseGene>();
    for (SynapseGene s : genome.synapses()) {
      if (s.source() < inputs) {
        bias[s.target()] += s.strength() * (setup.start().get(s.source()) + bias[s.source()]);
      } else {
        bias[s.target()] -= tanh ? s.strength() : 0;
        synapses.add(SynapseGene.of(s.source() - inputs, s.target() - inputs, (tanh ? 4 : 1) * s.strength()));
      }
    }
    for (int i = inputs; i < bias.length; i++) {
      neurons.add(genome.neurons().get(i).withBias((tanh ? 2 : 1) * bias[i]));
      start.add((tanh ? 2 : 1) * setup.start().get(i));
    }
    return new Setup(Genome.of(Transfer.SIGMOID, neurons, synapses), start);
  }

  /** The chart window is not needed for this: the calculation is in methods of its own. */
  @Test
  void centrality() throws Exception {
    int unique = 0;
    for (Case c : cases()) {
      Centrality now = Centrality.of(c.genome());
      compare(OldCentrality.of(c.old, "InDegree"), now.in(), 1e-15, c.name + " in");
      compare(OldCentrality.of(c.old, "OutDegree"), now.out(), 1e-15, c.name + " out");
      compare(OldCentrality.of(c.old, "Degree"), now.degree(), 1e-15, c.name + " degree");
      // The old betweenness is right only without alternative shortest paths, the old closeness hardly ever.
      if (OldCentrality.onlyOneShortestPath(c.genome())) {
        compare(OldCentrality.of(c.old, "Betweenness"), now.betweenness(), 1e-15, c.name + " betweenness");
        unique++;
      }
    }
    assertTrue(unique >= 3, "networks with unique shortest paths: " + unique);
  }

  /** The largest value is 1. Where all are 0, the old code divides by 0. */
  private static void compare(double[] old, double[] now, double tolerance, String name) {
    double[] expected = Arrays.stream(old).map(v -> Double.isNaN(v) ? 0 : v).toArray();
    assertArrayEquals(expected, now, tolerance, name);
  }
}
