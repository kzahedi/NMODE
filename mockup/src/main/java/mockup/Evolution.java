package mockup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/** A small stand-in for the real engine, so that the screens have something plausible to show. */
final class Evolution {
  private static final int TRIALS = 2;
  private static final int STEPS = 600;

  record Individual(int id, Individual parent, int born, Genome genome) {
    @Override
    public boolean equals(Object other) {
      return this == other;
    }

    @Override
    public int hashCode() {
      return id;
    }
  }

  /** One individual in one generation. Survivors are scored again every time. */
  record Score(Individual individual, double fitness, double afterCosts) {}

  record Generation(int number, List<Score> scores, Map<Individual, Score> of, double mean) {
    Score best() {
      return scores.getFirst();
    }
  }

  private final long seed;
  private int number;
  private int ids;
  private List<Individual> parents = List.of();
  private List<Individual> offspring = new ArrayList<>();

  Evolution(long seed) {
    this.seed = seed;
    var random = new SplittableRandom(seed);
    var root = new Individual(0, null, 0, Genome.empty(4));
    for (int i = 0; i < 50; i++) {
      Genome g = root.genome();
      for (int k = 0; k < 2; k++) {
        g = g.mutate(random, new Settings());
      }
      offspring.add(new Individual(++ids, null, 1, g));
    }
  }

  Generation next(Settings settings) {
    number++;
    var all = new ArrayList<>(parents);
    all.addAll(offspring);
    List<Score> scores =
        IntStream.range(0, all.size())
            .parallel()
            .mapToObj(i -> score(all.get(i), new SplittableRandom(seed * 31 + number * 1009L + i), settings))
            .sorted(Comparator.comparingDouble(Score::afterCosts).reversed())
            .toList();
    var of = new IdentityHashMap<Individual, Score>();
    scores.forEach(s -> of.put(s.individual(), s));
    double mean = scores.stream().mapToDouble(Score::fitness).average().orElse(0);
    reproduce(scores, settings);
    return new Generation(number, scores, of, mean);
  }

  private void reproduce(List<Score> scores, Settings settings) {
    var random = new SplittableRandom(seed * 17 + number);
    double max = scores.getFirst().afterCosts();
    double mean = scores.stream().mapToDouble(Score::afterCosts).average().orElse(0);
    double spread =
        Math.sqrt(scores.stream().mapToDouble(s -> Math.pow(s.afterCosts() - mean, 2)).average().orElse(0));
    double[] rate = new double[scores.size()];
    double sum = 0;
    for (int i = 0; i < rate.length; i++) {
      double behind = spread == 0 ? 0 : (max - scores.get(i).afterCosts()) / spread;
      rate[i] = Math.exp(-3 * settings.get(Settings.Key.SELECTION) * behind);
      sum += rate[i];
    }
    var keep = new ArrayList<Individual>();
    offspring = new ArrayList<>();
    for (int i = 0; i < rate.length; i++) {
      Individual parent = scores.get(i).individual();
      int children = poisson(random, rate[i] / sum * settings.get(Settings.Key.POPULATION));
      if (children > 0 || i == 0) {
        keep.add(parent);
      }
      for (int k = 0; k < children; k++) {
        offspring.add(new Individual(++ids, parent, number + 1, parent.genome().mutate(random, settings)));
      }
    }
    parents = keep;
  }

  private static int poisson(SplittableRandom random, double mean) {
    double limit = Math.exp(-mean);
    double product = random.nextDouble();
    int count = 0;
    while (product > limit) {
      product *= random.nextDouble();
      count++;
    }
    return count;
  }

  private static Score score(Individual individual, SplittableRandom random, Settings settings) {
    double sum = 0;
    for (int trial = 0; trial < TRIALS; trial++) {
      var pole = new SegmentedPole(1);
      pole.start(random, 1);
      var brain = new Genome.Brain(individual.genome());
      for (int step = 0; step < STEPS && !pole.failed(); step++) {
        pole.step(brain.step(pole.sensors()));
        sum += 0.6 * (1 - Math.min(1, Math.abs(pole.angle[0]) / pole.maxAngle))
            + 0.4 * (1 - Math.min(1, Math.abs(pole.x) / SegmentedPole.TRACK));
      }
    }
    double fitness = 100 * sum / (TRIALS * STEPS);
    Genome g = individual.genome();
    double costs = g.hidden() * settings.get(Settings.Key.NEURON_COST)
        + g.synapses().size() * settings.get(Settings.Key.SYNAPSE_COST);
    return new Score(individual, fitness, fitness - costs);
  }
}
