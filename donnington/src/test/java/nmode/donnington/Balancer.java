package nmode.donnington;

/** Calculates the best linear controller for a pole near upright, a linear-quadratic regulator. */
final class Balancer {
  private Balancer() {}

  /** The force is minus the sum of gain * sensor, in the units of the simulator. */
  static double[] gains(int segments) {
    SegmentedPole pole = SegmentedPoleTest.pole(segments);
    int size = 2 * segments + 2;
    // How one step changes the state, measured with small differences: next = a * state + b * force.
    double small = 1e-5;
    var a = new double[size][size];
    var b = new double[size][1];
    for (int c = 0; c <= size; c++) {
      double[] up = new double[size];
      double[] down = new double[size];
      if (c < size) {
        up[c] = small;
        down[c] = -small;
      }
      double[] high = after(pole, up, c < size ? 0 : small);
      double[] low = after(pole, down, c < size ? 0 : -small);
      for (int r = 0; r < size; r++) {
        double slope = (high[r] - low[r]) / (2 * small);
        if (c < size) {
          a[r][c] = slope;
        } else {
          b[r][0] = slope;
        }
      }
    }
    // Cost per step: state^2 + 0.01 * force^2. Repeating the Riccati equation finds the cost of all future steps. This
    // is its form with the closed loop (a - b * gains), because the shorter one is ruined by rounding errors.
    double forceWeight = 0.01;
    var cost = new double[size][size];
    double[] gains = new double[size];
    for (int i = 0; i < 20_000; i++) {
      double[][] bCost = Matrices.times(Matrices.transposed(b), cost);
      double[][] bCostA = Matrices.times(bCost, a);
      double weight = forceWeight + Matrices.times(bCost, b)[0][0];
      var closed = new double[size][size];
      for (int c = 0; c < size; c++) {
        gains[c] = bCostA[0][c] / weight;
        for (int r = 0; r < size; r++) {
          closed[r][c] = a[r][c] - b[r][0] * gains[c];
        }
      }
      cost = Matrices.times(Matrices.transposed(closed), Matrices.times(cost, closed));
      for (int r = 0; r < size; r++) {
        cost[r][r] += 1;
        for (int c = 0; c < size; c++) {
          cost[r][c] += forceWeight * gains[r] * gains[c];
        }
      }
    }
    return gains;
  }

  private static double[] after(SegmentedPole pole, double[] state, double force) {
    pole.set(state);
    pole.move(force);
    return SegmentedPoleTest.state(pole);
  }
}
