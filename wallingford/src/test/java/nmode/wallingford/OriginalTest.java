package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import nmode.donnington.Channel;
import nmode.donnington.Environment;
import nmode.donnington.Parameter;
import nmode.donnington.Spec;
import nmode.donnington.Step;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Does the evolution still work like the one of the original ISEE? Compared with what the original recorded, see
 * reference/README.md. The limit for p makes a false alarm unlikely (1 in 100 for new seeds), and the seeds are fixed.
 */
class OriginalTest {
  private static final double THRESHOLD = 0.01 / 5;

  // One mutation step: 5000 offspring of ten parents.

  private static final List<String> MEASURES =
      List.of("neurons", "synapses", "unchangedWeights", "weightChange", "bias");
  private static final int PARENTS = 10;
  private static final double WEIGHT = 2;

  @Test
  void mutatesLikeTheOriginal() throws Exception {
    for (int seed = 1; seed <= 4; seed++) {
      assertEquals(List.of(), mutationDifferences(seed, Map.of("legacy", "true")), "seed " + seed);
    }
    // The corrected mistakes concern few offspring.
    assertEquals(List.of(), mutationDifferences(1, Map.of()));
  }

  @Test
  void findsOtherMutations() throws Exception {
    assertTrue(mutationDifferences(1, Map.of("weightStep", "0.25")).contains("weightChange"));
    assertTrue(mutationDifferences(1, Map.of("newNeuron", "0.25")).contains("neurons"));
    assertTrue(mutationDifferences(1, Map.of("newSynapse", "0.2")).contains("synapses"));
    assertTrue(mutationDifferences(1, Map.of("connectivity", "0.25")).contains("neurons"));
  }

  /** How often weights and biases changed in the original. */
  private static Map<String, String> likeThen(Map<String, String> settings) {
    var all = new HashMap<>(settings);
    all.putIfAbsent("weightProbability", "0.9");
    all.putIfAbsent("biasProbability", "0.4");
    return all;
  }

  private static List<String> mutationDifferences(int seed, Map<String, String> settings) throws Exception {
    // The same parents as in the recording.
    var parentRandom = new Random(77);
    var parents = new ArrayList<Genome>();
    for (int i = 0; i < PARENTS; i++) {
      parents.add(parent(parentRandom, i % 4));
    }
    var mutation = new Mutation(EvolutionSettings.of(likeThen(settings)));
    var random = new Random(seed);
    var now = new Samples();
    for (int i = 0; i < 5000; i++) {
      measure(mutation.mutate(parents.get(i % PARENTS), random), now);
    }
    Samples before = Samples.read("mutation-step.csv");
    return MEASURES.stream()
        .filter(m -> !(Samples.mannWhitney(now.get(m), before.get(m)) >= THRESHOLD))
        .toList();
  }

  private static Genome parent(Random random, int hidden) {
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < 6 + hidden; i++) {
      neurons.add(NeuronGene.of(i < 4 ? NeuronType.INPUT : i < 6 ? NeuronType.OUTPUT : NeuronType.HIDDEN));
    }
    var synapses = new ArrayList<SynapseGene>();
    for (int target = 4; target < neurons.size(); target++) {
      for (int source = 0; source < neurons.size(); source++) {
        if (random.nextDouble() < 0.5) {
          synapses.add(SynapseGene.of(source, target, random.nextBoolean() ? WEIGHT : -WEIGHT));
        }
      }
    }
    return Genome.of(Transfer.TANH, neurons, synapses);
  }

  private static void measure(Genome genome, Samples samples) {
    double unchanged = 0;
    double sum = 0;
    int changed = 0;
    for (SynapseGene s : genome.synapses()) {
      double change = Math.abs(Math.abs(s.strength()) - WEIGHT);
      if (change == 0) {
        unchanged++;
      } else if (change < 1) {
        // Larger ones are new synapses.
        sum += change;
        changed++;
      }
    }
    samples.add("neurons", genome.neurons().size());
    samples.add("synapses", genome.synapses().size());
    samples.add("unchangedWeights", unchanged / Math.max(1, genome.synapses().size()));
    samples.add("weightChange", sum / Math.max(1, changed));
    samples.add("bias", genome.neurons().stream().mapToDouble(n -> Math.abs(n.bias())).sum());
  }

  // Whole runs: 30 with 200 generations on the old pole.

  private static final int RUNS = 30;
  private static final int GENERATIONS = 200;

  @Test
  void learnsLikeTheOriginal() throws Exception {
    assertEquals(List.of(), runDifferences(Map.of("legacy", "true")));
  }

  @Test
  void correctionsDoNoHarm() throws Exception {
    assertEquals(List.of(), runDifferences(Map.of()));
  }

  @ParameterizedTest
  @CsvSource({"weightStep, 0.4", "synapseCost, 1", "selectionStrength, 1", "keepBest, 5"})
  void findsOtherEvolutions(String setting, String value) throws Exception {
    assertTrue(!runDifferences(Map.of(setting, value)).isEmpty());
  }

  /** Each run becomes one number per measure, because the generations of a run depend on each other. */
  private static List<String> runDifferences(Map<String, String> settings) throws Exception {
    Samples now = runs(settings);
    Samples before = Samples.read("generations.csv");
    var differences = new ArrayList<String>();
    compare(now, before, "bestFitness", g -> g <= 50, differences);
    compare(now, before, "bestFitness", g -> g > 150, differences);
    compare(now, before, "meanFitness", g -> true, differences);
    compare(now, before, "individuals", g -> true, differences);
    compare(now, before, "bestSynapses", g -> true, differences);
    return differences;
  }

  private static void compare(Samples a, Samples b, String measure, IntPredicate generations, List<String> found) {
    double p = Samples.mannWhitney(averages(a, measure, generations), averages(b, measure, generations));
    if (!(p >= THRESHOLD)) {
      found.add(measure + " p=" + p);
    }
  }

  private static double[] averages(Samples samples, String measure, IntPredicate generations) {
    double[] run = samples.get("run");
    double[] generation = samples.get("generation");
    double[] value = samples.get(measure);
    var sums = new double[RUNS];
    var counts = new int[RUNS];
    assertEquals(RUNS * GENERATIONS, run.length);
    for (int i = 0; i < run.length; i++) {
      if (generations.test((int) generation[i])) {
        sums[(int) run[i]] += value[i];
        counts[(int) run[i]]++;
      }
    }
    for (int r = 0; r < RUNS; r++) {
      sums[r] /= counts[r];
    }
    return sums;
  }

  private static Samples runs(Map<String, String> settings) throws Exception {
    var all = new HashMap<>(likeThen(settings));
    all.put("sameStarts", "false");
    // Only one of the best stayed.
    all.putIfAbsent("keepBest", "1");
    Task task = new UnusedOutput(Tasks.named("old-pole"));
    var samples = new Samples();
    for (int run = 0; run < RUNS; run++) {
      var config =
          new RunConfig(
              1 + run, task, new Values(task.parameters(), Map.of()), NetworkPlan.STANDARD, EvolutionSettings.of(all));
      try (var evolution = new Evolution(config, 1)) {
        for (int g = 1; g <= GENERATIONS; g++) {
          Generation generation = evolution.next();
          samples.add("run", run);
          samples.add("generation", g);
          samples.add("individuals", generation.individuals().size());
          samples.add("bestFitness", generation.fittest().fitness());
          samples.add("meanFitness", generation.mean(Individual::fitness));
          samples.add("bestSynapses", generation.fittest().genome().synapses().size());
        }
      }
    }
    return samples;
  }

  /**
   * One more motor that does nothing. The original started with two outputs, but its pole read only the first, so its
   * networks carried an output that cost fitness and had no use.
   */
  private record UnusedOutput(Task task) implements Task {
    @Override
    public String name() {
      return task.name();
    }

    @Override
    public String description() {
      return task.description();
    }

    @Override
    public List<Parameter> parameters() {
      return task.parameters();
    }

    @Override
    public Environment create(Values values) {
      Environment pole = task.create(values);
      var motors = new ArrayList<>(pole.spec().motors());
      motors.add(new Channel("unused", -1, 1));
      var spec = new Spec(pole.spec().sensors(), motors);
      return new Environment() {
        @Override
        public Spec spec() {
          return spec;
        }

        @Override
        public double[] reset(long seed) {
          return pole.reset(seed);
        }

        @Override
        public Step step(double[] motors) {
          return pole.step(motors);
        }

        @Override
        public void close() {
          pole.close();
        }
      };
    }
  }
}
