package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.cholsey.LearningRule;
import nmode.cholsey.LearningRules;
import nmode.cholsey.Network;
import nmode.donnington.Environment;
import nmode.donnington.Spec;
import nmode.donnington.Trial;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

  /**
   * How far the generation is that is being made.
   *
   * @param done individuals that have been tested
   * @param again whether these are the further trials of the better half, after everyone had one
   */
  public record Progress(int done, int total, boolean again) {}

  private record Count(AtomicInteger trials, int perIndividual, int total, boolean again) {
    Count(int perIndividual, int total, boolean again) {
      this(new AtomicInteger(), perIndividual, total, again);
    }
  }

  private final int threads;
  private final ExecutorService workers;
  private final ConcurrentLinkedQueue<Environment> idle = new ConcurrentLinkedQueue<>();
  private final LearningRule rule;
  private volatile Count count;
  private RunConfig config;
  private State state;
  /** Only if somebody needs it. */
  private Body first;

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
    Environment environment = simulator();
    idle.add(environment);
    Body first = config.network().first(environment.spec(), settings);
    Individual individual = Individual.child(0, -1, -1, 0, 0, first).withOffspring(settings.whole("populationSize"));
    return new State(0, 1, List.of(individual));
  }

  /** The very first network, from which every newcomer comes. */
  private Body first() {
    if (first == null) {
      Environment environment = idle.poll();
      if (environment == null) {
        environment = simulator();
      }
      idle.add(environment);
      first = config.network().first(environment.spec(), config.evolutionAt(1));
    }
    return first;
  }

  public RunConfig config() {
    return config;
  }

  public State state() {
    return state;
  }

  /** With the settings of the generation that is made next or right now. */
  private Environment simulator() {
    return config.task().create(config.taskAt(state == null ? 1 : state.generation() + 1));
  }

  /** Null between two generations. Can be called from any thread. */
  public Progress progress() {
    Count now = count;
    return now == null ? null : new Progress(now.trials().get() / now.perIndividual(), now.total(), now.again());
  }

  /** Changes the settings from the next generation on. */
  public void change(Values settings) {
    change(config.taskAt(state.generation() + 1), settings);
  }

  /**
   * The same, also for the task. The networks must still fit, so the sensors and motors have to stay. Not while a
   * generation is being made.
   */
  public void change(Values task, Values settings) {
    int from = state.generation() + 1;
    if (task.equals(config.taskAt(from))) {
      config = config.changed(from, settings);
      return;
    }
    Environment old = idle.poll();
    if (old == null) {
      old = simulator();
    }
    Spec before = old.spec();
    old.close();
    closeIdle();
    Environment now = config.task().create(task);
    if (!now.spec().equals(before)) {
      now.close();
      throw new IllegalArgumentException("With these settings, the task has other sensors or motors. That needs a new run");
    }
    idle.add(now);
    config = config.changed(from, task, settings);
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
        everyone.add(Individual.child(id, parent.id(), mate(parent, id, settings), number, parent.origin(), parent.body()));
        id++;
      }
    }
    for (int i = 0; i < settings.whole("newcomers"); i++) {
      everyone.add(Individual.child(id++, 0, -1, number, number, first()));
    }
    try {
      evaluate(everyone, number, settings);
    } finally {
      count = null;
    }
    everyone.sort(Comparator.comparingDouble(Individual::rank).reversed());

    double[] fitness = everyone.stream().mapToDouble(Individual::afterCosts).toArray();
    var random = Seeds.random(config.seed(), Seeds.SELECTION, number);
    int[] offspring =
        settings.whole("ways") == 0 && settings.whole("youth") == 0
            ? Selection.offspring(fitness, settings, random)
            : Selection.offspring(
                fitness, everyone.stream().mapToLong(i -> group(i, number, settings)).toArray(), settings, random);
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

  /** Who competes with whom: new lines with each other, and all others with those that behave in the same way. */
  static long group(Individual individual, int number, Values settings) {
    if (number - individual.origin() < settings.whole("youth")) {
      return -1;
    }
    long ways = settings.whole("ways");
    long group = 0;
    // More than two would make too many classes for a population.
    for (double trait : individual.traits().subList(0, Math.min(2, individual.traits().size()))) {
      group = group * Math.max(1, ways) + (long) Math.clamp(trait * ways, 0, Math.max(0, ways - 1));
    }
    return group;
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
    var parents = new HashMap<Long, Individual>();
    state.survivors().forEach(i -> parents.put(i.id(), i));
    parallel(number, everyone.size(), i -> everyone.set(i, born(everyone.get(i), number, settings, parents)));

    int trials = settings.whole("trials");
    int first = settings.on("screening") ? 1 : trials;
    var scores = new double[everyone.size()][trials];
    var traits = new double[everyone.size()][trials][];
    var everyoneOnce = new Count(first, everyone.size(), false);
    count = everyoneOnce;
    parallel(
        number, everyone.size() * first,
        k -> {
          trial(everyone.get(k / first), number, k % first, settings, scores[k / first], traits[k / first]);
          everyoneOnce.trials().incrementAndGet();
        });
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
      var betterAgain = new Count(more, better.length, true);
      count = betterAgain;
      parallel(
          number, better.length * more,
          k -> {
            int i = better[k / more];
            int t = first + k % more;
            trial(everyone.get(i), number, t, settings, scores[i], traits[i]);
            betterAgain.trials().incrementAndGet();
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
      everyone.set(i, now.evaluated(fitness[i], fitness[i] - costs, average(traits[i])));
    }
  }

  /** Over the trials that took place. */
  private static List<Double> average(double[][] traits) {
    double[][] known = Arrays.stream(traits).filter(Objects::nonNull).toArray(double[][]::new);
    return known.length == 0
        ? List.of()
        : IntStream.range(0, known[0].length)
            .mapToObj(k -> Arrays.stream(known).mapToDouble(t -> t[k]).average().orElse(0))
            .toList();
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

  private Individual born(Individual individual, int number, Values settings, Map<Long, Individual> parents) {
    if (individual.born() != number) {
      return individual;
    }
    Individual mate = parents.get(individual.mate());
    Child child = child(config, settings, individual.body(), mate == null ? null : mate.body(), individual.id());
    int older = mate == null ? individual.origin() : Math.min(individual.origin(), mate.origin());
    return Individual.child(individual.id(), individual.parent(), individual.mate(), number, child.exchanged() ? number : older, child.body());
  }

  /** @param exchanged whether a design comes from the second parent */
  record Child(Body body, boolean exchanged) {}

  /**
   * The offspring with this id. Always the same, so it can be made again if only the parents were saved.
   *
   * @param settings of the generation in which it was born
   * @param mate the second parent or null
   */
  static Child child(RunConfig config, Values settings, Body parent, Body mate, long id) {
    var mutation = new Mutation(settings);
    var random = Seeds.random(config.seed(), Seeds.MUTATION, id);
    Mirror mirror = config.network().mirror();
    ModulePlan plan = config.network().modules();
    if (plan != null) {
      ModuleChanges.Child child =
          new ModuleChanges(plan, mutation, settings, random)
              .child(parent.modules(), mate == null ? null : mate.modules(), id);
      return new Child(Body.of(plan, child.modules()), child.exchanged());
    }
    Genome genome = parent.genome();
    Genome changed =
        mirror == null ? mutation.mutate(genome, random) : mirror.full(mutation.mutate(mirror.half(genome), random));
    return new Child(new Body(changed, null), false);
  }

  /** Writes the results to the place of this trial. */
  private void trial(
      Individual individual, int number, int trial, Values settings, double[] scores, double[][] traits) {
    var network = new Network(individual.genome(), rule);
    Result done = trial(network, trialSeed(config, number, individual.id(), trial), settings.on("randomActivity"));
    scores[trial] = done.fitness();
    traits[trial] = done.traits();
  }

  /** The seed of a trial, for repeating it. */
  public static long trialSeed(RunConfig config, int generation, long id, int trial) {
    Values settings = config.evolutionAt(generation);
    return settings.on("sameStarts")
        ? Seeds.of(config.seed(), Seeds.TRIAL, generation, trial)
        : Seeds.of(config.seed(), Seeds.TRIAL, generation, trial, id);
  }

  private record Result(double fitness, double[] traits) {
    static Result of(Trial trial) {
      double fitness = trial.finish();
      return new Result(fitness, trial.traits().stream().mapToDouble(d -> d).toArray());
    }
  }

  /** A simulator outside this program can crash, so a failed trial is repeated once with a new one. */
  private Result trial(Network network, long seed, boolean randomActivity) {
    Environment environment = idle.poll();
    if (environment == null) {
      environment = simulator();
    }
    try {
      Result result;
      try {
        result = Result.of(new Trial(network, environment, seed, randomActivity));
      } catch (RuntimeException e) {
        environment.close();
        environment = simulator();
        result = Result.of(new Trial(network, environment, seed, randomActivity));
      }
      idle.add(environment);
      if (workers.isShutdown()) {
        closeIdle(); // Too late for close, which does not wait for the trials that are going on.
      }
      return result;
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
