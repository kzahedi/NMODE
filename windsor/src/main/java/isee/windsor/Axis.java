package isee.windsor;

import java.util.ArrayList;
import java.util.List;

/** Round numbers for an axis. The range always includes 0. */
record Axis(double min, double max, double step) {
  static Axis of(double low, double high, int lines, boolean whole) {
    double min = Double.isFinite(low) ? Math.min(0, low) : 0;
    double max = Double.isFinite(high) ? Math.max(0, high) : 0;
    if (max - min < 1e-9) {
      max = min + 1;
    }
    double rough = (max - min) / lines;
    double power = Math.pow(10, Math.floor(Math.log10(rough)));
    double step = 10 * power;
    for (double factor : new double[] {5, 2.5, 2, 1}) {
      if (factor * power >= rough * 0.999) {
        step = factor * power;
      }
    }
    if (whole) {
      step = Math.max(1, Math.ceil(step));
    }
    return new Axis(step * Math.floor(min / step + 1e-9), step * Math.ceil(max / step - 1e-9), step);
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
    for (int digits = 0; digits < 6; digits++) {
      double scaled = step * Math.pow(10, digits);
      if (Math.abs(scaled - Math.rint(scaled)) < 1e-6) {
        return digits;
      }
    }
    return 6;
  }
}
