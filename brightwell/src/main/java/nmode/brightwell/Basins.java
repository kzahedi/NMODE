package nmode.brightwell;

import nmode.cholsey.LearningRule;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronType;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Which long-term behaviour (attractor) each starting point leads to, and how many steps it takes to get there. All
 * starting points with the same number end in the same steady state, cycle or chaotic motion; if there is more than one
 * number, the network remembers where it started. From each point the network runs the warm-up; two points belong
 * together if they end on the same cycle, or, without a cycle, if all activations have about the same average and
 * extent. Points that need longer than the warm-up appear as a behaviour of their own.
 *
 * @param y null if only one start activation is varied
 * @param attractor for each value of y (first index; only 0 if y is null) and x, the index in {@code attractors}, or
 *     {@link #NONE}
 * @param steps for each start, the number of steps after which the network stays on its cycle, 0 if it starts there, or
 *     {@link #NONE} if it does not end in a cycle
 * @param attractors the one with most starting points first
 */
public record Basins(Axis x, Axis y, int[][] attractor, int[][] steps, List<Attractor> attractors) {
  /** No attractor: activations grow without limit, or there are more than {@link #MAX_ATTRACTORS}. */
  public static final int NONE = -1;

  /** Only networks whose steady states form a line or area have so many. */
  public static final int MAX_ATTRACTORS = 256;

  /** Activations as large as this are taken as growing without limit. */
  private static final double UNLIMITED = 1e9;

  /**
   * @param period length of the cycle, 1 for a steady state, 0 if there is no short cycle
   * @param states the activations of all neurons at each step of the cycle. Without a cycle, their averages.
   * @param starts how many of the starting points lead here
   */
  public record Attractor(int period, double[][] states, int starts) {}

  /**
   * @param x the {@link Parameter.Activation} of a neuron that is not an input
   * @param y the same for another neuron, or null
   * @param maxPeriod longest cycle to look for
   * @param tolerance largest difference of two activations that count as equal, for example 0.0001. Two attractors
   *     that are closer than 100 times this are taken as one.
   */
  public static Basins calculate(
      Setup setup, Axis x, Axis y, int warmUp, int maxPeriod, double tolerance, Monitor monitor) {
    checkStart(setup, x);
    if (y != null) {
      checkStart(setup, y);
    }
    int rows = y == null ? 1 : y.count();
    int[][] steps = new int[rows][x.count()];
    var ends = new End[rows][x.count()];
    LearningRule rule = setup.rule();
    Tasks.parallel(
        rows,
        monitor,
        row -> {
          Network network = setup.network(rule);
          var run = new Run(network, warmUp, maxPeriod, tolerance);
          for (int column = 0; column < x.count(); column++) {
            setup.restart(network);
            x.parameter().apply(network, x.value(column));
            if (y != null) {
              y.parameter().apply(network, y.value(row));
            }
            ends[row][column] = run.end();
            steps[row][column] = run.settled;
          }
        });
    return group(x, y, steps, ends, 100 * tolerance);
  }

  private static void checkStart(Setup setup, Axis axis) {
    axis.parameter().check(setup.genome());
    if (!(axis.parameter() instanceof Parameter.Activation a)
        || setup.genome().neurons().get(a.neuron()).type() == NeuronType.INPUT) {
      throw new IllegalArgumentException(
          "Starting points are activations of output or hidden neurons, not the " + axis.parameter().name());
    }
  }

  /** In a fixed order, so that the result does not depend on which row was finished first. */
  private static Basins group(Axis x, Axis y, int[][] steps, End[][] ends, double near) {
    var known = new ArrayList<End>();
    int[] starts = new int[MAX_ATTRACTORS];
    int[][] found = new int[ends.length][x.count()];
    for (int row = 0; row < ends.length; row++) {
      for (int column = 0; column < x.count(); column++) {
        End end = ends[row][column];
        int k = NONE;
        if (end != null) {
          k = 0;
          while (k < known.size() && !known.get(k).same(end, near)) {
            k++;
          }
          if (k == MAX_ATTRACTORS) {
            k = NONE;
          } else {
            if (k == known.size()) {
              known.add(end);
            }
            starts[k]++;
          }
        }
        found[row][column] = k;
      }
    }
    int[] order =
        IntStream.range(0, known.size())
            .boxed()
            .sorted(Comparator.comparingInt(k -> -starts[k]))
            .mapToInt(k -> k)
            .toArray();
    int[] rank = new int[known.size()];
    var attractors = new ArrayList<Attractor>();
    for (int i = 0; i < order.length; i++) {
      rank[order[i]] = i;
      End end = known.get(order[i]);
      attractors.add(new Attractor(end.period, end.states, starts[order[i]]));
    }
    for (int[] row : found) {
      for (int column = 0; column < row.length; column++) {
        row[column] = row[column] == NONE ? NONE : rank[row[column]];
      }
    }
    return new Basins(x, y, found, steps, List.copyOf(attractors));
  }

  /**
   * Where a run ended.
   *
   * @param states the cycle, or the averages
   * @param extent without a cycle, how far each activation moves
   */
  private record End(int period, double[][] states, double[] extent) {

    boolean same(End other, double near) {
      if (period != other.period) {
        return false;
      }
      if (period == 0) {
        for (int i = 0; i < extent.length; i++) {
          // Averages over some hundred chaotic steps of the same attractor differ by a few percent of its extent.
          double allowed = near + 0.15 * extent[i];
          if (!(Math.abs(states[0][i] - other.states[0][i]) <= allowed)
              || !(Math.abs(extent[i] - other.extent[i]) <= 2 * allowed)) {
            return false;
          }
        }
        return true;
      }
      for (double[] state : states) {
        if (close(state, other.states[0], near)) {
          return true;
        }
      }
      return false;
    }
  }

  /** The runs of one row, with memory that is used again for each start. */
  private static final class Run {
    private final Network network;
    private final int warmUp;
    private final int maxPeriod;
    private final double tolerance;
    private final double[][] path;
    private int settled;

    Run(Network network, int warmUp, int maxPeriod, double tolerance) {
      this.network = network;
      this.warmUp = warmUp;
      this.maxPeriod = maxPeriod;
      this.tolerance = tolerance;
      // A cycle counts only if it lasts for some time; chaos comes close to its past by chance.
      path = new double[warmUp + 3 * maxPeriod + 1][network.size()];
    }

    /** Null if activations grow without limit. */
    End end() {
      read(path[0]);
      for (int t = 1; t < path.length; t++) {
        network.step();
        read(path[t]);
      }
      settled = NONE;
      int last = path.length - 1;
      for (double a : path[last]) {
        if (!(Math.abs(a) < UNLIMITED)) {
          return null;
        }
      }
      for (int p = 1; p <= maxPeriod; p++) {
        if (repeats(p)) {
          return cycle(p);
        }
      }
      return average();
    }

    private void read(double[] state) {
      for (int i = 0; i < state.length; i++) {
        state[i] = network.activation(i);
      }
    }

    private boolean repeats(int period) {
      for (int t = warmUp; t + period < path.length; t++) {
        if (!close(path[t], path[t + period], tolerance)) {
          return false;
        }
      }
      return true;
    }

    private End cycle(int period) {
      int begin = path.length - period;
      double[][] states = new double[period][];
      for (int k = 0; k < period; k++) {
        states[k] = path[begin + k].clone();
      }
      int t = begin - 1;
      while (t >= 0 && close(path[t], states[Math.floorMod(t - begin, period)], 100 * tolerance)) {
        t--;
      }
      settled = t + 1;
      return new End(period, states, null);
    }

    private End average() {
      int size = network.size();
      double[] sum = new double[size];
      double[] min = new double[size];
      double[] max = new double[size];
      Arrays.fill(min, Double.POSITIVE_INFINITY);
      Arrays.fill(max, Double.NEGATIVE_INFINITY);
      int count = Math.max(500, warmUp);
      for (int t = 0; t < count; t++) {
        network.step();
        for (int i = 0; i < size; i++) {
          double a = network.activation(i);
          sum[i] += a;
          min[i] = Math.min(min[i], a);
          max[i] = Math.max(max[i], a);
        }
      }
      for (int i = 0; i < size; i++) {
        sum[i] /= count;
        max[i] -= min[i];
      }
      return new End(0, new double[][] {sum}, max);
    }
  }

  private static boolean close(double[] a, double[] b, double distance) {
    for (int i = 0; i < a.length; i++) {
      if (!(Math.abs(a[i] - b[i]) <= distance)) {
        return false;
      }
    }
    return true;
  }

  /** One line for each start. */
  public void writeCsv(Appendable out) throws IOException {
    String second = y == null ? "" : y.parameter().name() + ",";
    out.append(x.parameter().name()).append(',').append(second).append("attractor,period,steps\n");
    for (int row = 0; row < attractor.length; row++) {
      for (int column = 0; column < x.count(); column++) {
        int a = attractor[row][column];
        int period = a == NONE ? 0 : attractors.get(a).period();
        if (y == null) {
          Csv.row(out, x.value(column), a, period, steps[row][column]);
        } else {
          Csv.row(out, x.value(column), y.value(row), a, period, steps[row][column]);
        }
      }
    }
  }
}
