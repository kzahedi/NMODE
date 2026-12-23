package nmode.wallingford;

import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Everyone who was evaluated in one generation, parents and offspring, the best after costs first.
 *
 * @param number counted from 1
 */
public record Generation(int number, List<Individual> individuals) {
  public Generation {
    individuals = List.copyOf(individuals);
  }

  /** Highest fitness before costs. */
  public Individual fittest() {
    return individuals.stream()
        .max(Comparator.comparingDouble(i -> Double.isFinite(i.fitness()) ? i.fitness() : Double.NEGATIVE_INFINITY))
        .orElseThrow();
  }

  /** Average over everyone with a valid fitness, not only over those who survive (bug 17). */
  public double mean(ToDoubleFunction<Individual> value) {
    return individuals.stream()
        .filter(i -> Double.isFinite(i.fitness()))
        .mapToDouble(value)
        .average()
        .orElse(Double.NaN);
  }

  /** Standard deviation of the fitness. */
  public double deviation() {
    double mean = mean(Individual::fitness);
    return Math.sqrt(mean(i -> (i.fitness() - mean) * (i.fitness() - mean)));
  }
}
