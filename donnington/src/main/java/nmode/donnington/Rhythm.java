package nmode.donnington;

/**
 * How evenly a value rises and falls: 1 for a sine, near 0 for noise, a slow drift, or a value that stays the same. The
 * value is compared with itself one period later, where it should be the same, and half a period later, where it should be
 * the opposite. The period that fits best counts, so none is prescribed.
 */
final class Rhythm {
  /** The beginning, until the robot has found its pace, in seconds. */
  private static final double START = 2;
  /** Periods, in seconds. The longest needs to be seen at least twice. */
  private static final double SHORTEST = 0.4;
  private static final double LONGEST = 4;

  /** Periods in steps, both even. */
  private final int shortest;
  private final int longest;
  private final double[] values;
  private final double[] first;
  private final double[] second;
  private final double[] firstSquares;
  private final double[] secondSquares;
  private final double[] products;
  private int start;
  private int count;
  private double origin;

  Rhythm(double stepsPerSecond) {
    // Below four steps, a period has no shape.
    shortest = Math.max(4, even(SHORTEST * stepsPerSecond));
    longest = Math.max(shortest, even(LONGEST * stepsPerSecond));
    start = (int) Math.round(START * stepsPerSecond);
    values = new double[longest + 1];
    first = new double[longest + 1];
    second = new double[longest + 1];
    firstSquares = new double[longest + 1];
    secondSquares = new double[longest + 1];
    products = new double[longest + 1];
  }

  private static int even(double steps) {
    return 2 * (int) Math.round(steps / 2);
  }

  void add(double value) {
    if (start > 0) {
      start--;
      origin = value;
      return;
    }
    double now = value - origin;
    values[count % values.length] = now;
    for (int lag = shortest / 2; lag <= longest && lag <= count; lag++) {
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
    for (int period = shortest; period <= longest && 2 * period <= count; period += 2) {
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
