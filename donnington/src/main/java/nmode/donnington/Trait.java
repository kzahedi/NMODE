package nmode.donnington;

/**
 * Something that tells one behaviour from another, with its place on an axis from 0 to 1.
 *
 * @param from the value at 0
 * @param to the value at 1; if the axis is open, the one in the middle, and no value is quite at the end
 */
public record Trait(String name, double from, double to, boolean open) {
  public Trait {
    if (!(from < to)) {
      throw new IllegalArgumentException(name + ": " + from + " must be below " + to);
    }
  }

  public double share(double value) {
    double share = Math.max(0, (value - from) / (to - from));
    return Math.clamp(open ? share / (share + 1) : share, 0, 1);
  }

  public double value(double share) {
    return from + (to - from) * (open ? share / Math.max(1e-9, 1 - share) : share);
  }
}
