package nmode.donnington;

/**
 * How evenly a value rises and falls: 1 for a sine, near 0 for noise, a slow drift, or a value that stays the same. The
 * value is compared with itself one period later, where it should be the same, and half a period later, where it should be
 * the opposite. The period that fits best counts, so none is prescribed.
 */
final class Rhythm {
  /** The beginning, until the robot has found its pace, in steps. */
  private static final int START = 100;
  /** Periods, in steps. The longest needs to be seen at least twice. */
  private static final int SHORTEST = 20;
  private static final int LONGEST = 200;

  private final double[] values = new double[LONGEST + 1];
  private final double[] first = new double[LONGEST + 1];
  private final double[] second = new double[LONGEST + 1];
  private final double[] firstSquares = new double[LONGEST + 1];
  private final double[] secondSquares = new double[LONGEST + 1];
  private final double[] products = new double[LONGEST + 1];
  private int start = START;
  private int count;
  private double origin;

  void add(double value) {
    if (start > 0) {
      start--;
      origin = value;
      return;
    }
    double now = value - origin;
    values[count % values.length] = now;
    for (int lag = SHORTEST / 2; lag <= LONGEST && lag <= count; lag++) {
      double then = values[(count - lag) % values.length];
      first[lag] += then;
      second[lag] += now;
      firstSquares[lag] += then * then;
      secondSquares[lag] += now * now;
      products[lag] += then * now;
    }
    count++;
  }

  /** From 0 to 1; 0 as long as there is too little to compare. */
  double evenness() {
    double best = 0;
    for (int period = SHORTEST; period <= LONGEST && 2 * period <= count; period += 2) {
      best = Math.max(best, (correlation(period) - correlation(period / 2)) / 2);
    }
    return best;
  }

  private double correlation(int lag) {
    double n = count - lag;
    double one = firstSquares[lag] - first[lag] * first[lag] / n;
    double other = secondSquares[lag] - second[lag] * second[lag] / n;
    double both = products[lag] - first[lag] * second[lag] / n;
    return one < 1e-9 || other < 1e-9 ? 0 : both / Math.sqrt(one * other);
  }
}
