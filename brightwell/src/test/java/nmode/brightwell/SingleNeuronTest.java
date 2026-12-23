package nmode.brightwell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.Transfer;
import java.util.List;
import org.junit.jupiter.api.Test;

/** One neuron with a synapse to itself can be calculated by hand. */
class SingleNeuronTest {
  private static final Parameter BIAS = new Parameter.Bias(0);
  private static final Parameter WEIGHT = new Parameter.Weight(0);
  private static final Parameter START = new Parameter.Activation(0);

  /** a = w * tanh(a) has one solution up to w = 1, then 0 becomes unstable and two others appear. */
  @Test
  void bifurcationShowsTheFixedPoints() {
    var axis = new Axis(WEIGHT, 0.5, 3, 26);
    var plot =
        Bifurcation.calculate(
            Setup.of(Examples.single(Transfer.TANH, 1, 0)).withStart(0, 0.1),
            axis,
            Sweep.RESTART,
            List.of(Reading.activation(0)),
            2000,
            3,
            Monitor.NONE);
    for (int c = 0; c < axis.count(); c++) {
      double w = axis.value(c);
      if (Math.abs(w - 1) > 0.05) {
        double expected = w < 1 ? 0 : Examples.root(a -> w * Math.tanh(a) - a, 1e-6, 10);
        for (double a : plot.values()[0][c]) {
          assertEquals(expected, a, 1e-9, "weight " + w);
        }
      }
    }
  }

  /** The slope at the steady state 0 is w, so it becomes unstable at w = -1 and a cycle of two appears. */
  @Test
  void periodDoublesWhereTheSlopePassesMinusOne() {
    var x = new Axis(WEIGHT, -2, 0.9, 30);
    var y = new Axis(START, 0.5, 1, 2);
    PeriodMap map =
        PeriodMap.calculate(
            Setup.of(Examples.single(Transfer.TANH, 1, 0)), x, y, PeriodMap.ALL_NEURONS, 5000, 9, 1e-6, Monitor.NONE);
    for (int c = 0; c < x.count(); c++) {
      double w = x.value(c);
      if (Math.abs(w + 1) > 0.02) {
        assertEquals(w < -1 ? 2 : 1, map.period()[0][c], "weight " + w);
        assertEquals(w < -1 ? 2 : 1, map.period()[1][c], "weight " + w);
      }
    }
  }

  /** With the sigmoid, the two biases between which the cycle of two exists follow from w * f'(a) = -1. */
  @Test
  void periodDoublesAtTheRightBias() {
    double w = -8;
    // f' = y * (1 - y) = 1/8
    double y1 = (1 - Math.sqrt(1 - 4.0 / 8)) / 2;
    double a1 = Math.log(y1 / (1 - y1));
    double low = a1 - w * y1;
    double high = -a1 - w * (1 - y1);
    var x = new Axis(BIAS, 0, 8, 161);
    var y = new Axis(WEIGHT, w, w, 1);
    PeriodMap map =
        PeriodMap.calculate(
            Setup.of(Examples.single(Transfer.SIGMOID, w, 0)).withStart(0, 0.1), x, y, 0, 5000, 9, 1e-6, Monitor.NONE);
    for (int c = 0; c < x.count(); c++) {
      double b = x.value(c);
      if (Math.abs(b - low) > 0.03 && Math.abs(b - high) > 0.03) {
        assertEquals(b > low && b < high ? 2 : 1, map.period()[0][c], "bias " + b);
      }
    }
  }

  @Test
  void basinsAreSplitAtTheUnstableFixedPoint() {
    double w = 8;
    double b = -3.7;
    double unstable = Examples.root(a -> b + w / (1 + Math.exp(-a)) - a, -1.5, 1.5);
    double low = Examples.root(a -> b + w / (1 + Math.exp(-a)) - a, -5, -1.5);
    double high = Examples.root(a -> b + w / (1 + Math.exp(-a)) - a, 1.5, 6);
    var x = new Axis(START, -6, 6, 1001);
    Basins basins =
        Basins.calculate(
            Setup.of(Examples.single(Transfer.SIGMOID, w, b)), x, null, 300, 9, 1e-6, Monitor.NONE);
    assertEquals(2, basins.attractors().size());
    int lower = basins.attractor()[0][0];
    int upper = basins.attractor()[0][1000];
    assertEquals(low, basins.attractors().get(lower).states()[0][0], 1e-9);
    assertEquals(high, basins.attractors().get(upper).states()[0][0], 1e-9);
    assertTrue(basins.attractors().get(0).starts() >= basins.attractors().get(1).starts());
    int slowest = 0;
    for (int c = 0; c < x.count(); c++) {
      assertEquals(x.value(c) < unstable ? lower : upper, basins.attractor()[0][c], "start " + x.value(c));
      slowest = basins.steps()[0][c] > basins.steps()[0][slowest] ? c : slowest;
    }
    // Next to the border it takes longest to settle.
    assertEquals(unstable, x.value(slowest), 0.02);
  }

  /** Between the two folds, the state depends on the direction from which the bias came. */
  @Test
  void sweepsInBothDirectionsShowHysteresis() {
    double w = 8;
    // The folds are where the slope w * f' is 1.
    double y1 = (1 - Math.sqrt(1 - 4.0 / 8)) / 2;
    double a1 = Math.log(y1 / (1 - y1));
    double upperFold = a1 - w * y1;
    double lowerFold = -a1 - w * (1 - y1);
    var axis = new Axis(BIAS, -7, -1, 301);
    Setup setup = Setup.of(Examples.single(Transfer.SIGMOID, w, 0));
    var output = List.of(Reading.output(0));
    var up = Bifurcation.calculate(setup, axis, Sweep.UPWARDS, output, 500, 1, Monitor.NONE);
    var down = Bifurcation.calculate(setup, axis, Sweep.DOWNWARDS, output, 500, 1, Monitor.NONE);
    for (int c = 0; c < axis.count(); c++) {
      double b = axis.value(c);
      if (Math.abs(b - upperFold) > 0.03 && Math.abs(b - lowerFold) > 0.03) {
        assertEquals(b > upperFold, up.values()[0][c][0] > 0.5, "up, bias " + b);
        assertEquals(b > lowerFold, down.values()[0][c][0] > 0.5, "down, bias " + b);
      }
    }
  }

  @Test
  void randomStartsShowBothStates() {
    var axis = new Axis(WEIGHT, 2, 3, 200);
    Setup setup = Setup.of(Examples.single(Transfer.TANH, 1, 0));
    var output = List.of(Reading.output(0));
    var plot = Bifurcation.calculate(setup, axis, Sweep.RANDOM, output, 100, 1, Monitor.NONE);
    int positive = 0;
    for (double[] column : plot.values()[0]) {
      positive += column[0] > 0 ? 1 : 0;
    }
    assertTrue(positive > 60 && positive < 140, "positive: " + positive);
    assertEquals(
        plot.values()[0][17][0],
        Bifurcation.calculate(setup, axis, Sweep.RANDOM, output, 100, 1, Monitor.NONE).values()[0][17][0]);
  }

  @Test
  void returnMapLiesOnTheFunctionOfTheNeuron() {
    Genome genome = Examples.single(Transfer.SIGMOID, -9, 4);
    var map = ReturnMap.calculate(Setup.of(genome), Reading.output(0), Reading.output(0), 1, 0, 50);
    assertEquals(50, map.x().length);
    for (int i = 0; i < 50; i++) {
      assertEquals(1 / (1 + Math.exp(-(4 - 9 * map.x()[i]))), map.y()[i], 1e-14);
    }
    assertNotEquals(map.x()[0], map.y()[0]);
  }
}
