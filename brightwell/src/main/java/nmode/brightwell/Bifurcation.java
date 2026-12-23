package nmode.brightwell;

import java.io.IOException;
import java.util.List;

/**
 * Which values occur in the long run while one parameter changes. A single line is a steady state, several lines are a
 * cycle, a cloud is chaos or a very long cycle; where the picture changes, the network changes its behaviour. For each
 * value of the parameter the network runs the warm-up, which is not shown, and then the steps whose values are kept.
 *
 * @param names of the readings
 * @param values for each reading and each value of the axis, the values after each step
 */
public record Bifurcation(Axis axis, List<String> names, double[][][] values) {

  public static Bifurcation calculate(
      Setup setup, Axis axis, Sweep sweep, List<Reading> readings, int warmUp, int steps, Monitor monitor) {
    double[][][] values = new double[readings.size()][axis.count()][steps];
    sweep.run(
        setup,
        axis,
        monitor,
        (column, network) -> {
          for (int t = 0; t < warmUp; t++) {
            network.step();
          }
          for (int t = 0; t < steps; t++) {
            network.step();
            for (int r = 0; r < values.length; r++) {
              values[r][column][t] = readings.get(r).of(network);
            }
          }
        });
    return new Bifurcation(axis, readings.stream().map(Reading::name).toList(), values);
  }

  /** One line for each value of the parameter and each step. */
  public void writeCsv(Appendable out) throws IOException {
    out.append(axis.parameter().name()).append(",step,").append(String.join(",", names)).append('\n');
    for (int c = 0; c < axis.count() && values.length > 0; c++) {
      for (int t = 0; t < values[0][c].length; t++) {
        var row = new Object[values.length + 2];
        row[0] = axis.value(c);
        row[1] = t;
        for (int r = 0; r < values.length; r++) {
          row[r + 2] = values[r][c][t];
        }
        Csv.row(out, row);
      }
    }
  }
}
