package nmode.wallingford;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.DoubleStream;

/** Columns of numbers by name, and a test whether two of them come from the same distribution. */
final class Samples {
  private final Map<String, List<Double>> columns = new LinkedHashMap<>();

  /** Reads a recorded table of the original program. */
  static Samples read(String file) throws IOException {
    List<String> lines = Files.readAllLines(Path.of(System.getProperty("reference.dir"), "baseline", file));
    var samples = new Samples();
    String[] names = lines.getFirst().split(",");
    for (String line : lines.subList(1, lines.size())) {
      String[] cells = line.split(",");
      for (int i = 0; i < names.length; i++) {
        samples.add(names[i], Double.parseDouble(cells[i]));
      }
    }
    return samples;
  }

  void add(String name, double value) {
    columns.computeIfAbsent(name, n -> new ArrayList<>()).add(value);
  }

  double[] get(String name) {
    return columns.get(name).stream().mapToDouble(Double::doubleValue).toArray();
  }

  /**
   * Mann-Whitney test: two-sided p value from the normal approximation, which is good enough from about 10 values on.
   * Corrected for ties.
   */
  static double mannWhitney(double[] a, double[] b) {
    double n = a.length;
    double m = b.length;
    double[] all = DoubleStream.concat(Arrays.stream(a), Arrays.stream(b)).sorted().toArray();
    double[] sorted = a.clone();
    Arrays.sort(sorted);
    double ranks = 0;
    double ties = 0;
    int next = 0;
    for (int start = 0, end; start < all.length; start = end) {
      end = start;
      while (end < all.length && all[end] == all[start]) {
        end++;
      }
      double count = end - start;
      ties += count * count * count - count;
      for (; next < sorted.length && sorted[next] == all[start]; next++) {
        ranks += (start + 1 + end) / 2.0;
      }
    }
    double wins = ranks - n * (n + 1) / 2;
    double variance = n * m / 12 * (n + m + 1 - ties / ((n + m) * (n + m - 1)));
    if (variance == 0) {
      return 1;
    }
    double z = Math.max(0, Math.abs(wins - n * m / 2) - 0.5) / Math.sqrt(variance);
    return Math.min(1, 2 * upperTail(z));
  }

  /** Standard normal distribution above z, with an error below 1e-7 (Abramowitz and Stegun 26.2.17). */
  private static double upperTail(double z) {
    double t = 1 / (1 + 0.2316419 * z);
    double sum = t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))));
    return Math.exp(-z * z / 2) / Math.sqrt(2 * Math.PI) * sum;
  }
}
