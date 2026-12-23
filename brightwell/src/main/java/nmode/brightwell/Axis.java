package nmode.brightwell;

/**
 * A parameter and the evenly spaced values it takes, both ends included.
 *
 * @param count number of values, at least 1
 */
public record Axis(Parameter parameter, double from, double to, int count) {

  public Axis {
    if (count < 1) {
      throw new IllegalArgumentException("An axis needs at least one value, not " + count);
    }
    if (!Double.isFinite(from) || !Double.isFinite(to)) {
      throw new IllegalArgumentException("A range from %s to %s is not possible".formatted(from, to));
    }
  }

  public double value(int index) {
    if (index == 0) {
      return from;
    }
    return index == count - 1 ? to : from + index * ((to - from) / (count - 1));
  }

  /**
   * The same range with about 1 / factor of the values. For a first quick result: with factor 4 on both axes, a map
   * takes 1/16 of the time.
   */
  public Axis coarse(int factor) {
    return new Axis(parameter, from, to, count == 1 ? 1 : Math.max(2, (count - 1) / factor + 1));
  }
}
