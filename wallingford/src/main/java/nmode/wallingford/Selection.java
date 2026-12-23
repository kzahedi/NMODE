package nmode.wallingford;

import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * How many offspring everyone gets. The expected number falls exponentially with the distance to the best fitness,
 * measured in standard deviations; the actual one is drawn from a Poisson distribution. Together all have
 * {@code populationSize} offspring on average.
 */
public final class Selection {
  private Selection() {}

  /** Expected offspring for each fitness, after costs. Whoever has no valid fitness gets none. */
  static double[] birthRates(double[] fitness, double strength, double populationSize) {
    int n = fitness.length;
    double best = Double.NEGATIVE_INFINITY;
    double sum = 0;
    int valid = 0;
    for (double f : fitness) {
      if (Double.isFinite(f)) {
        best = Math.max(best, f);
        sum += f;
        valid++;
      }
    }
    double[] rates = new double[n];
    if (valid == 0) {
      Arrays.fill(rates, populationSize / (double) n);
      return rates;
    }
    double mean = sum / valid;
    double squares = 0;
    for (double f : fitness) {
      if (Double.isFinite(f)) {
        squares += (f - mean) * (f - mean);
      }
    }
    double deviation = Math.sqrt(squares / (valid - 1));
    double total = 0;
    for (int i = 0; i < n; i++) {
      if (Double.isFinite(fitness[i])) {
        // Bug 1: if all are equal, the original divides by 0 and the population dies out.
        rates[i] = deviation > 0 ? Math.exp(-strength * ((best - fitness[i]) / deviation)) : 1;
        total += rates[i];
      }
    }
    for (int i = 0; i < n; i++) {
      rates[i] *= populationSize / total;
    }
    return rates;
  }

  /** The original without the correction of bug 1. */
  static double[] legacyBirthRates(double[] fitness, double strength, int populationSize) {
    double best = Double.NEGATIVE_INFINITY;
    double sum = 0;
    for (double f : fitness) {
      best = f > best ? f : best;
      sum += f;
    }
    double mean = sum / fitness.length;
    double squares = 0;
    for (double f : fitness) {
      squares += (f - mean) * (f - mean);
    }
    double deviation = Math.sqrt(squares / (fitness.length - 1));
    double[] rates = new double[fitness.length];
    double total = 0;
    for (int i = 0; i < rates.length; i++) {
      rates[i] = Math.exp(-strength * ((best - fitness[i]) / deviation));
      total += rates[i];
    }
    for (int i = 0; i < rates.length; i++) {
      rates[i] *= populationSize / total;
    }
    return rates;
  }

  /** Offspring for each fitness. The order must be best first, because the first {@code keepBest} always stay. */
  public static int[] offspring(double[] sortedFitness, Values settings, RandomGenerator random) {
    int populationSize = settings.whole("populationSize");
    double strength = settings.number("selectionStrength");
    double[] rates =
        settings.on("legacy")
            ? legacyBirthRates(sortedFitness, strength, populationSize)
            : birthRates(sortedFitness, strength, populationSize);
    int[] offspring = new int[rates.length];
    for (int i = 0; i < rates.length; i++) {
      offspring[i] = poisson(rates[i], random);
      if (i < settings.whole("keepBest")) {
        offspring[i] = Math.max(1, offspring[i]);
      }
    }
    return offspring;
  }

  /**
   * The same for a population in groups that hardly compete with each other. One half of the offspring is divided equally
   * between the groups, and the other half goes to the best ones of all. The best of each group always stays.
   *
   * @param groups for each fitness the number of its group
   */
  static int[] offspring(double[] sortedFitness, long[] groups, Values settings, RandomGenerator random) {
    double strength = settings.number("selectionStrength");
    double half = settings.whole("populationSize") / 2.0;
    double[] rates = birthRates(sortedFitness, strength, half);
    var members = new LinkedHashMap<Long, List<Integer>>();
    for (int i = 0; i < groups.length; i++) {
      if (Double.isFinite(sortedFitness[i])) {
        members.computeIfAbsent(groups[i], g -> new ArrayList<>()).add(i);
      }
    }
    var stays = new boolean[rates.length];
    for (List<Integer> group : members.values()) {
      double[] own =
          birthRates(group.stream().mapToDouble(i -> sortedFitness[i]).toArray(), strength, half / members.size());
      for (int k = 0; k < own.length; k++) {
        rates[group.get(k)] += own[k];
      }
      stays[group.getFirst()] = true;
    }
    int[] offspring = new int[rates.length];
    for (int i = 0; i < rates.length; i++) {
      offspring[i] = poisson(rates[i], random);
      if (stays[i] || i < settings.whole("keepBest")) {
        offspring[i] = Math.max(1, offspring[i]);
      }
    }
    return offspring;
  }

  /** The same draws as in the original. Large means are split, because exp(-mean) becomes 0. */
  static int poisson(double mean, RandomGenerator random) {
    int count = 0;
    double rest = mean;
    while (rest > 500) {
      count += poisson(500, random);
      rest -= 500;
    }
    double limit = Math.exp(-rest);
    double product = random.nextDouble();
    while (product > limit) {
      count++;
      product *= random.nextDouble();
    }
    return count;
  }
}
