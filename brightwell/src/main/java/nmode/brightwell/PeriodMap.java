package nmode.brightwell;

import nmode.cholsey.LearningRule;
import nmode.cholsey.Network;
import java.io.IOException;

/**
 * How long the cycle is that the network ends up in, for each pair of values of two parameters (iso-periodic plot).
 * Areas of equal number belong to the same kind of behaviour: 1 is a steady state, 2 a flip between two states, 0
 * means that no short cycle was found, so chaos, a long cycle or a network that has not settled yet. For each pair
 * the network runs the warm-up from the start of the setup; the period is the number of steps until all activations
 * are back where they were, up to the tolerance.
 *
 * @param period for each value of y (first index) and x
 */
public record PeriodMap(Axis x, Axis y, int[][] period) {
  /** Compare the activations of all neurons. */
  public static final int ALL_NEURONS = -1;

  /**
   * @param neuron the only neuron that must be back where it was, or {@link #ALL_NEURONS}
   * @param maxPeriod longest cycle to look for; the original ISEE used 9
   * @param tolerance largest difference of two activations that count as equal; the original ISEE used 0.0001
   */
  public static PeriodMap calculate(
      Setup setup, Axis x, Axis y, int neuron, int warmUp, int maxPeriod, double tolerance, Monitor monitor) {
    x.parameter().check(setup.genome());
    y.parameter().check(setup.genome());
    int first = neuron == ALL_NEURONS ? 0 : neuron;
    int end = neuron == ALL_NEURONS ? setup.genome().neurons().size() : neuron + 1;
    LearningRule rule = setup.rule();
    int[][] period = new int[y.count()][x.count()];
    Tasks.parallel(
        y.count(),
        monitor,
        row -> {
          Network network = setup.network(rule);
          double[] before = new double[network.size()];
          for (int column = 0; column < x.count(); column++) {
            setup.restart(network);
            x.parameter().apply(network, x.value(column));
            y.parameter().apply(network, y.value(row));
            for (int t = 0; t < warmUp; t++) {
              network.step();
            }
            period[row][column] = period(network, before, first, end, maxPeriod, tolerance);
          }
        });
    return new PeriodMap(x, y, period);
  }

  private static int period(Network network, double[] before, int first, int end, int maxPeriod, double tolerance) {
    for (int i = first; i < end; i++) {
      before[i] = network.activation(i);
    }
    for (int p = 1; p <= maxPeriod; p++) {
      network.step();
      boolean back = true;
      for (int i = first; i < end && back; i++) {
        // Written so that infinite activations are not a cycle.
        back = Math.abs(network.activation(i) - before[i]) <= tolerance;
      }
      if (back) {
        return p;
      }
    }
    return 0;
  }

  /** One line for each pair of values. */
  public void writeCsv(Appendable out) throws IOException {
    Csv.row(out, x.parameter().name(), y.parameter().name(), "period");
    for (int row = 0; row < y.count(); row++) {
      for (int column = 0; column < x.count(); column++) {
        Csv.row(out, x.value(column), y.value(row), period[row][column]);
      }
    }
  }
}
