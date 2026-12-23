package nmode.donnington;

/** A sensor or motor, in the units of the simulator. */
public record Channel(String name, double min, double max) {
  public Channel {
    if (!(min < max)) {
      throw new IllegalArgumentException(name + ": " + min + " must be below " + max);
    }
  }

  /** From the range of the channel to -1..1. Values outside the range stay outside. */
  public double toUnit(double value) {
    return min == -max ? value / max : 2 * (value - min) / (max - min) - 1;
  }

  /** From -1..1 to the range of the channel. */
  public double fromUnit(double unit) {
    return min == -max ? unit * max : min + (unit + 1) / 2 * (max - min);
  }
}
