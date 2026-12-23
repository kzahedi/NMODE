package nmode.windsor;

import java.util.ArrayList;
import java.util.List;

/** Round numbers for an axis. */
record Scale(double min, double max, double step) {
  /** Reaches beyond this range to the next round numbers, and always includes 0. */
  static Scale of(double low, double high, int lines, boolean whole) {
    double min = Double.isFinite(low) ? Math.min(0, low) : 0;
    double max = Double.isFinite(high) ? Math.max(0, high) : 0;
    if (max - min < 1e-9) {
      max = min + 1;
    }
    double step = step(max - min, lines, whole);
    return new Scale(step * Math.floor(min / step + 1e-9), step * Math.ceil(max / step - 1e-9), step);
  }

  /** The round numbers inside this range, which may begin and end anywhere. */
  static Scale inside(double low, double high, int lines) {
    double step = step(high - low, lines, false);
    return new Scale(step * Math.ceil(low / step - 1e-9), step * Math.floor(high / step + 1e-9), step);
  }

  private static double step(double range, int lines, boolean whole) {
    double rough = range / lines;
    double power = Math.pow(10, Math.floor(Math.log10(rough)));
    double step = 10 * power;
    for (double factor : new double[] {5, 2.5, 2, 1}) {
      if (factor * power >= rough * 0.999) {
        step = factor * power;
      }
    }
    return whole ? Math.max(1, Math.ceil(step)) : step;
  }

  List<Double> lines() {
    var all = new ArrayList<Double>();
    for (long i = Math.round(min / step); i <= Math.round(max / step); i++) {
      all.add(i * step);
    }
    return all;
  }

  /** How many digits the numbers need. */
  int digits() {
    for (int digits = 0; digits < 9; digits++) {
      double scaled = step * Math.pow(10, digits);
      if (Math.abs(scaled - Math.rint(scaled)) < 1e-6) {
        return digits;
      }
    }
    return 9;
  }
}
