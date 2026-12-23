package mockup;

import java.util.stream.IntStream;

/** Two neurons with sigmoid output that feed each other and themselves: small, but enough for chaos. */
record TwoNeurons(double w11, double w12, double w21, double w22, double bias1, double bias2) {

  static final TwoNeurons CHAOS = new TwoNeurons(-20, 6, -6, 0, -2, 3);
  static final TwoNeurons THREE = new TwoNeurons(14, -10, -4, 15, 0.7, -2.1);

  static double sigmoid(double x) {
    return 1 / (1 + Math.exp(-x));
  }

  void step(double[] a) {
    double o1 = sigmoid(a[0]);
    double o2 = sigmoid(a[1]);
    a[0] = bias1 + w11 * o1 + w12 * o2;
    a[1] = bias2 + w21 * o1 + w22 * o2;
  }

  double get(int i) {
    return switch (i) {
      case 0 -> w11;
      case 1 -> w12;
      case 2 -> w21;
      case 3 -> w22;
      case 4 -> bias1;
      default -> bias2;
    };
  }

  TwoNeurons with(int i, double v) {
    return new TwoNeurons(
        i == 0 ? v : w11, i == 1 ? v : w12, i == 2 ? v : w21, i == 3 ? v : w22, i == 4 ? v : bias1, i == 5 ? v : bias2);
  }

  /** How often the output of neuron 1 is found in each cell, while parameter {@code varied} runs along x. */
  int[][] bifurcation(int varied, double min, double max, int columns, int rows) {
    return IntStream.range(0, columns)
        .parallel()
        .mapToObj(c -> {
          TwoNeurons net = with(varied, min + (max - min) * c / (columns - 1));
          int[] cells = new int[rows];
          double[] a = {0.1, 0.1};
          for (int i = 0; i < 500; i++) {
            net.step(a);
          }
          for (int i = 0; i < 500; i++) {
            net.step(a);
            cells[(int) ((1 - sigmoid(a[0])) * (rows - 1))]++;
          }
          return cells;
        })
        .toArray(int[][]::new);
  }

  /** For every start: which attractor it reaches, and after how many steps. */
  record Basins(int[][] attractor, int[][] steps, int count) {}

  Basins basins(double range, int size) {
    double[][][] ends = new double[size][size][];
    int[][] steps = new int[size][size];
    IntStream.range(0, size).parallel().forEach(row -> {
      for (int col = 0; col < size; col++) {
        double[] a = {range * (2.0 * col / (size - 1) - 1), range * (1 - 2.0 * row / (size - 1))};
        ends[row][col] = settle(a, steps, row, col);
      }
    });
    int[][] group = new int[size][size];
    var known = new java.util.ArrayList<double[]>();
    for (int row = 0; row < size; row++) {
      for (int col = 0; col < size; col++) {
        double[] e = ends[row][col];
        int found = -1;
        for (int k = 0; k < known.size(); k++) {
          if (Math.abs(known.get(k)[0] - e[0]) + Math.abs(known.get(k)[1] - e[1]) < 0.6) {
            found = k;
            break;
          }
        }
        if (found < 0) {
          known.add(e);
          found = known.size() - 1;
        }
        group[row][col] = found;
      }
    }
    return new Basins(group, steps, known.size());
  }

  /** Mean and minimum of neuron 1 on the attractor tell the attractors apart. */
  private double[] settle(double[] a, int[][] steps, int row, int col) {
    double[][] path = new double[400][];
    for (int i = 0; i < path.length; i++) {
      step(a);
      path[i] = a.clone();
    }
    double sum = 0;
    double min = 1e9;
    for (int i = 0; i < 120; i++) {
      step(a);
      sum += a[0];
      min = Math.min(min, a[0]);
    }
    // Settled when the path stays close to where it is one attractor period (at most 12 steps) later.
    int settled = path.length;
    for (int period = 1; period <= 12; period++) {
      int i = path.length - 1 - period;
      while (i >= 0
          && Math.abs(path[i][0] - path[i + period][0]) + Math.abs(path[i][1] - path[i + period][1]) < 0.01) {
        i--;
      }
      settled = Math.min(settled, i + 2);
    }
    steps[row][col] = settled;
    return new double[] {sum / 120, min};
  }

  double[] orbit(int skip, int count) {
    double[] a = {0.1, 0.1};
    for (int i = 0; i < skip; i++) {
      step(a);
    }
    double[] out = new double[count];
    for (int i = 0; i < count; i++) {
      step(a);
      out[i] = sigmoid(a[0]);
    }
    return out;
  }
}
