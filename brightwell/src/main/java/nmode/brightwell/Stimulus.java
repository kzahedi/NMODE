package nmode.brightwell;

import java.util.Arrays;
import java.util.Random;

/**
 * A parameter that changes while the network runs.
 *
 * @param parameter mostly the {@link Parameter.Activation} of an input neuron. For another neuron, its output is forced
 *     to this value for one step, then it computes its own activation again.
 * @param values the value before each step
 */
public record Stimulus(Parameter parameter, double[] values) {

  /** Low, then high for a while, then low again. */
  public static Stimulus pulse(Parameter parameter, double low, double high, int before, int during, int after) {
    double[] values = constant(low, before + during + after);
    Arrays.fill(values, before, before + during, high);
    return new Stimulus(parameter, values);
  }

  /** Rises in the first third of the middle part, stays high in the second and falls in the last. */
  public static Stimulus ramp(Parameter parameter, double low, double high, int before, int during, int after) {
    double[] values = constant(low, before + during + after);
    int third = Math.max(1, (int) (during / 3.0 + 0.5));
    for (int i = 0; i < during; i++) {
      double height = (double) (i < third ? i : 3 * third - i) / third;
      values[before + i] = i >= third && i < 2 * third ? high : low + height * (high - low);
    }
    return new Stimulus(parameter, values);
  }

  /** Random values from low to high in the middle part. */
  public static Stimulus noise(
      Parameter parameter, double low, double high, int before, int during, int after, long seed) {
    double[] values = constant(low, before + during + after);
    var random = new Random(seed);
    for (int i = 0; i < during; i++) {
      values[before + i] = low + random.nextDouble() * (high - low);
    }
    return new Stimulus(parameter, values);
  }

  private static double[] constant(double value, int count) {
    double[] values = new double[count];
    Arrays.fill(values, value);
    return values;
  }
}
