package nmode.brightwell;

import nmode.cholsey.Network;
import java.io.IOException;
import java.util.List;

/**
 * What the network does step by step from its start: how it settles into its long-term behaviour, or how it answers
 * to a changing input. The network simply runs, and the chosen numbers are written down after each step. How long
 * every starting point takes to settle is in {@link Basins#steps}.
 *
 * @param names of the readings
 * @param values for each reading its value at the start (index 0) and after each step
 */
public record Transient(List<String> names, double[][] values) {

  public static Transient calculate(Setup setup, List<Reading> readings, int steps) {
    return calculate(setup, readings, steps, null);
  }

  /** As many steps as the stimulus has values. */
  public static Transient calculate(Setup setup, List<Reading> readings, Stimulus stimulus) {
    stimulus.parameter().check(setup.genome());
    return calculate(setup, readings, stimulus.values().length, stimulus);
  }

  private static Transient calculate(Setup setup, List<Reading> readings, int steps, Stimulus stimulus) {
    Network network = setup.network(setup.rule());
    double[][] values = new double[readings.size()][steps + 1];
    for (int t = 0; t <= steps; t++) {
      if (t > 0) {
        if (stimulus != null) {
          stimulus.parameter().apply(network, stimulus.values()[t - 1]);
        }
        network.step();
      }
      for (int r = 0; r < values.length; r++) {
        values[r][t] = readings.get(r).of(network);
      }
    }
    return new Transient(readings.stream().map(Reading::name).toList(), values);
  }

  /** One line per step. */
  public void writeCsv(Appendable out) throws IOException {
    out.append("step,").append(String.join(",", names)).append('\n');
    int length = values.length == 0 ? 0 : values[0].length;
    for (int t = 0; t < length; t++) {
      var row = new Object[values.length + 1];
      row[0] = t;
      for (int r = 0; r < values.length; r++) {
        row[r + 1] = values[r][t];
      }
      Csv.row(out, row);
    }
  }
}
