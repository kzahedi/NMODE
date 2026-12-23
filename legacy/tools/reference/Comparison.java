package reference;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.DoubleStream;

/**
 * Do two files like generations.csv come from the same evolution? {@code Comparison <new file> <reference file>}
 *
 * <p>Every run is reduced to five averages over its generations. Each average is compared with a Mann-Whitney test. The
 * files differ if one of the five has p below 0.002, so equal programs are called different in about 1 of 100 cases.
 * The generations within a run depend on each other, therefore only whole runs count as samples.
 */
public final class Comparison {
  static final double THRESHOLD = 0.01 / 5;

  private Comparison() {}

  public record Result(String name, double median, double referenceMedian, double p) {
    public boolean differs() {
      return !(p >= THRESHOLD);
    }
  }

  public static void main(String[] args) throws IOException {
    List<Result> results = compare(Csv.read(Path.of(args[0])), Csv.read(Path.of(args[1])));
    System.out.println("average per run                    median  reference         p");
    for (Result r : results) {
      System.out.printf(Locale.ROOT, "%-32s %8.3f %10.3f %9.5f%s%n", r.name(), r.median(), r.referenceMedian(), r.p(),
          r.differs() ? "  differs" : "");
    }
    if (results.stream().anyMatch(Result::differs)) {
      System.exit(1);
    }
  }

  public static List<Result> compare(List<Csv.Row> rows, List<Csv.Row> reference) {
    return List.of(
        compare("best fitness, generations 1-50", rows, reference, "bestFitness", g -> g <= 50),
        compare("best fitness, from 151", rows, reference, "bestFitness", g -> g > 150),
        compare("mean fitness", rows, reference, "meanFitness", g -> true),
        compare("individuals", rows, reference, "individuals", g -> true),
        compare("synapses of the best", rows, reference, "bestSynapses", g -> true));
  }

  private static Result compare(
      String name, List<Csv.Row> rows, List<Csv.Row> reference, String column, IntPredicate generations) {
    double[] a = averages(rows, column, generations);
    double[] b = averages(reference, column, generations);
    return new Result(name, Baseline.median(a), Baseline.median(b), mannWhitney(a, b));
  }

  /** One sorted average per run. */
  private static double[] averages(List<Csv.Row> rows, String column, IntPredicate generations) {
    int runs = (int) rows.stream().map(r -> r.integer("run")).distinct().count();
    if (rows.size() != runs * Baseline.GENERATIONS) {
      throw new IllegalArgumentException(runs + " runs, but " + rows.size() + " generations");
    }
    double[] averages = rows.stream()
        .filter(r -> generations.test(r.integer("generation")))
        .collect(Collectors.groupingBy(
            r -> r.integer("run"), Collectors.averagingDouble(r -> r.number(column))))
        .values().stream().mapToDouble(Double::doubleValue).toArray();
    Arrays.sort(averages);
    return averages;
  }

  /** Two-sided p value from the normal approximation, which is good enough from about 10 values on. Corrected for ties. */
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
