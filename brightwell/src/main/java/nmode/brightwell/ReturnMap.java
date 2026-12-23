package nmode.brightwell;

import nmode.cholsey.Network;
import java.io.IOException;
import java.util.Arrays;

/**
 * A value of the network against a later one, step after step in the long run (first return map, Poincaré map). A few
 * points are a cycle, a closed curve is a slow rotation that never repeats, a curve or cloud with folds is chaos. The
 * network runs the warm-up, then every step gives one point: x is the first reading now, y the second one {@code delay}
 * steps later. With delay 0 and two different neurons this is a picture of the attractor itself.
 */
public record ReturnMap(String nameX, String nameY, int delay, double[] x, double[] y) {

  public static ReturnMap calculate(Setup setup, Reading x, Reading y, int delay, int warmUp, int points) {
    Network network = setup.network(setup.rule());
    for (int t = 0; t < warmUp; t++) {
      network.step();
    }
    double[] seriesX = new double[points + delay];
    double[] seriesY = new double[points + delay];
    for (int t = 0; t < points + delay; t++) {
      if (t > 0) {
        network.step();
      }
      seriesX[t] = x.of(network);
      seriesY[t] = y.of(network);
    }
    return of(x.name(), y.name(), seriesX, seriesY, delay);
  }

  /** From two recorded series of the same length, for example sensors of a robot. */
  public static ReturnMap of(String nameX, String nameY, double[] seriesX, double[] seriesY, int delay) {
    if (seriesX.length != seriesY.length || delay < 0 || delay > seriesX.length) {
      throw new IllegalArgumentException(
          "Series of %d and %d values with delay %d".formatted(seriesX.length, seriesY.length, delay));
    }
    return new ReturnMap(
        nameX,
        nameY,
        delay,
        Arrays.copyOf(seriesX, seriesX.length - delay),
        Arrays.copyOfRange(seriesY, delay, seriesY.length));
  }

  /** One line per point. */
  public void writeCsv(Appendable out) throws IOException {
    Csv.row(out, nameX, nameY + " after " + delay + " steps");
    for (int i = 0; i < x.length; i++) {
      Csv.row(out, x[i], y[i]);
    }
  }
}
