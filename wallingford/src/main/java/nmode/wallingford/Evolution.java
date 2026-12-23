package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.cholsey.LearningRule;
import nmode.cholsey.LearningRules;
import nmode.cholsey.Network;
import nmode.donnington.Environment;
import nmode.donnington.Trial;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/**
 * The evolution, one generation at a time: the survivors get offspring, the offspring are changed, everyone is
 * evaluated, and the fitness decides who survives with how many offspring.
 *
 * <p>Results depend only on the {@link RunConfig}, not on the number of threads. One thread at a time may use it.
 */
public final class Evolution implements AutoCloseable {
  /** Where a run stands after a generation. Enough to go on. */
  public record State(int generation, long nextId, List<Individual> survivors) {
    public State {
      survivors = List.copyOf(survivors);
    }
  }

  private final int threads;
  private final ExecutorService workers;
  private final ConcurrentLinkedQueue<Environment> idle = new ConcurrentLinkedQueue<>();
  private final LearningRule rule;
  private RunConfig config;
  private State state;

  public Evolution(RunConfig config, int threads) {
    this(config, null, threads);
  }

  /** Goes on from a saved state. */
  public Evolution(RunConfig config, State saved, int threads) {
    this.config = config;
    this.threads = threads;
    String ruleName = config.network().learningRule();
    rule = ruleName == null ? null : LearningRules.named(ruleName);
    state = saved != null ? saved : start();
    workers =
        Executors.newFixedThreadPool(
            threads, Thread.ofPlatform().daemon().name("evolution-", 1).factory());
  }

  private State start() {
    Values settings = config.evolutionAt(1);
    Environment environment = config.task().create(config.taskSettings());
    idle.add(environment);
    Body first = config.network().first(environment.spec(), settings);
    Individual individual = Individual.child(0, -1, -1, 0, first).withOffspring(settings.whole("populationSize"));
    return new State(0, 1, List.of(individual));
  }

  public RunConfig config() {
    return config;
  }

  public State state() {
    return state;
  }

  /** Changes the settings from the next generation on. */
  public void change(Values settings) {
    config = config.changed(state.generation() + 1, settings);
  }

  /** Makes one generation. If it is interrupted, the state stays as before. */
  public Generation next() throws InterruptedException {
    int number = state.generation() + 1;
    Values settings = config.evolutionAt(number);
    var everyone = new ArrayList<Individual>(state.survivors());
    long id = state.nextId();
    for (Individual parent : state.survivors()) {
      for (int i = 0; i < parent.offspring(); i++) {
        // Still with the genome of the parent; the worker changes it.
        everyone.add(Individual.child(id, parent.id(), mate(parent, id, settings), number, parent.body()));
        id++;
      }
    }
    evaluate(everyone, number, settings);
    everyone.sort(Comparator.comparingDouble(Individual::rank).reversed());

    double[] fitness = everyone.stream().mapToDouble(Individual::afterCosts).toArray();
    int[] offspring = Selection.offspring(fitness, settings, Seeds.random(config.seed(), Seeds.SELECTION, number));
    var survivors = new ArrayList<Individual>();
    for (int i = 0; i < offspring.length; i++) {
      everyone.set(i, everyone.get(i).withOffspring(offspring[i]));
      if (offspring[i] > 0) {
        survivors.add(everyone.get(i));
      }
    }
    if (survivors.isEmpty()) {
      // Only by bad luck and without keepBest. The run should not end because of it.
      everyone.set(0, everyone.getFirst().withOffspring(1));
      survivors.add(everyone.getFirst());
    }
    state = new State(number, id, survivors);
    return new Generation(number, everyone);
  }

  /** The id of a second parent, or -1. Whoever has more offspring is also chosen more often. */
  private long mate(Individual parent, long child, Values settings) {
    double crossover = settings.number("crossover");
    if (config.network().modules() == null || crossover == 0) {
      return -1;
    }
    var random = Seeds.random(config.seed(), Seeds.MATE, child);
    if (random.nextDouble() >= crossover) {
      return -1;
    }
    int others = -parent.offspring();
    for (Individual i : state.survivors()) {
      others += i.offspring();
    }
    int chosen = others == 0 ? 0 : random.nextInt(others);
    for (Individual i : state.survivors()) {
      if (i.id() != parent.id()) {
        chosen -= i.offspring();
        if (chosen < 0) {
          return i.id();
        }
      }
    }
    return -1;
  }

  private void evaluate(List<Individual> everyone, int number, Values settings) throws InterruptedException {
    var parents = new HashMap<Long, Body>();
    state.survivors().forEach(i -> parents.put(i.id(), i.body()));
    parallel(number, everyone.size(), i -> everyone.set(i, born(everyone.get(i), number, settings, parents)));

    int trials = settings.whole("trials");
    int first = settings.on("screening") ? 1 : trials;
    var scores = new double[everyone.size()][trials];
    parallel(
        number, everyone.size() * first,
        k -> scores[k / first][k % first] = trial(everyone.get(k / first), number, k % first, settings));
    var fitness = new double[everyone.size()];
    if (first == trials) {
      Arrays.setAll(fitness, i -> together(scores[i], settings));
    } else {
      int more = trials - first;
      int[] better =
          IntStream.range(0, fitness.length)
              .boxed()
              .sorted(Comparator.comparingDouble((Integer i) -> valid(scores[i][0])).reversed())
              .limit((fitness.length + 1) / 2)
              .mapToInt(i -> i)
              .toArray();
      parallel(
          number, better.length * more,
          k -> {
            int i = better[k / more];
            int t = first + k % more;
            scores[i][t] = trial(everyone.get(i), number, t, settings);
          });
      double lowest = Double.POSITIVE_INFINITY;
      var tested = new boolean[fitness.length];
      for (int i : better) {
        tested[i] = true;
        fitness[i] = together(scores[i], settings);
        lowest = Math.min(lowest, valid(fitness[i]));
      }
      for (int i = 0; i < fitness.length; i++) {
        if (!tested[i]) {
          fitness[i] = Double.isNaN(scores[i][0]) ? Double.NaN : Math.min(scores[i][0], lowest);
        }
      }
    }
    for (int i = 0; i < fitness.length; i++) {
      Individual now = everyone.get(i);
      double costs =
          settings.number("neuronCost") * now.hidden()
              + settings.number("synapseCost") * now.genome().synapses().size();
      everyone.set(i, now.evaluated(fitness[i], fitness[i] - costs));
    }
  }

  /** For comparing: a trial without a valid result is the worst. */
  private static double valid(double fitness) {
    return Double.isNaN(fitness) ? Double.NEGATIVE_INFINITY : fitness;
  }

  /** The average of all trials, or something between it and the worst one. */
  private static double together(double[] scores, Values settings) {
    double sum = 0;
    double worst = Double.POSITIVE_INFINITY;
    for (double score : scores) {
      sum += score;
      worst = Math.min(worst, score);
    }
    double mean = sum / scores.length;
    double weight = settings.number("worstWeight");
    return weight == 0 ? mean : (1 - weight) * mean + weight * worst;
  }

  private interface Job {
    void run(int number) throws InterruptedException;
  }

  /** Does the jobs 0 to {@code count - 1} on all threads. */
  private void parallel(int generation, int count, Job job) throws InterruptedException {
    var next = new AtomicInteger();
    var running = new ArrayList<Future<?>>();
    for (int t = 0; t < Math.min(threads, count); t++) {
      running.add(
          workers.submit(
              () -> {
                for (int i = next.getAndIncrement(); i < count; i = next.getAndIncrement()) {
                  if (Thread.interrupted()) {
                    throw new InterruptedException();
                  }
                  job.run(i);
                }
                return null;
              }));
    }
    try {
      for (Future<?> f : running) {
        f.get();
      }
    } catch (ExecutionException e) {
      throw new IllegalStateException(
          "Generation %d could not be evaluated: %s".formatted(generation, e.getCause().getMessage()), e.getCause());
    } finally {
      next.set(count);
      running.forEach(f -> f.cancel(true));
    }
  }

  private Individual born(Individual individual, int number, Values settings, Map<Long, Body> parents) {
    if (individual.born() != number) {
      return individual;
    }
    Body body = child(config, settings, individual.body(), parents.get(individual.mate()), individual.id());
    return Individual.child(individual.id(), individual.parent(), individual.mate(), number, body);
  }

  /**
   * The offspring with this id. Always the same, so it can be made again if only the parents were saved.
   *
   * @param settings of the generation in which it was born
   * @param mate the second parent or null
   */
  static Body child(RunConfig config, Values settings, Body parent, Body mate, long id) {
    var mutation = new Mutation(settings);
    var random = Seeds.random(config.seed(), Seeds.MUTATION, id);
    Mirror mirror = config.network().mirror();
    ModulePlan plan = config.network().modules();
    if (plan != null) {
      return Body.of(
          plan,
          new ModuleChanges(plan, mutation, settings, random)
              .child(parent.modules(), mate == null ? null : mate.modules(), id));
    }
    Genome genome = parent.genome();
    return new Body(
        mirror == null ? mutation.mutate(genome, random) : mirror.full(mutation.mutate(mirror.half(genome), random)),
        null);
  }

  private double trial(Individual individual, int number, int trial, Values settings) {
    var network = new Network(individual.genome(), rule);
    return trial(network, trialSeed(config, number, individual.id(), trial), settings.on("randomActivity"));
  }

  /** The seed of a trial, for repeating it. */
  public static long trialSeed(RunConfig config, int generation, long id, int trial) {
    Values settings = config.evolutionAt(generation);
    return settings.on("sameStarts")
        ? Seeds.of(config.seed(), Seeds.TRIAL, generation, trial)
        : Seeds.of(config.seed(), Seeds.TRIAL, generation, trial, id);
  }

  /** A simulator outside this program can crash, so a failed trial is repeated once with a new one. */
  private double trial(Network network, long seed, boolean randomActivity) {
    Environment environment = idle.poll();
    if (environment == null) {
      environment = config.task().create(config.taskSettings());
    }
    try {
      double fitness;
      try {
        fitness = new Trial(network, environment, seed, randomActivity).finish();
      } catch (RuntimeException e) {
        environment.close();
        environment = config.task().create(config.taskSettings());
        fitness = new Trial(network, environment, seed, randomActivity).finish();
      }
      idle.add(environment);
      if (workers.isShutdown()) {
        closeIdle(); // Too late for close, which does not wait for the trials that are going on.
      }
      return fitness;
    } catch (RuntimeException e) {
      environment.close();
      throw e;
    }
  }

  @Override
  public void close() {
    workers.shutdownNow();
    closeIdle();
  }

  private void closeIdle() {
    for (Environment e = idle.poll(); e != null; e = idle.poll()) {
      e.close();
    }
  }
}
