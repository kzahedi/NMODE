package isee.wallingford;

import isee.cholsey.Genome;
import isee.cholsey.LearningRule;
import isee.cholsey.LearningRules;
import isee.cholsey.Network;
import isee.donnington.Environment;
import isee.donnington.Trial;
import isee.donnington.Values;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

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
    Genome first = config.network().first(environment.spec(), settings);
    var individual =
        new Individual(0, -1, 0, first, Double.NaN, Double.NaN, settings.whole("populationSize"));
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
        everyone.add(new Individual(id++, parent.id(), number, parent.genome(), Double.NaN, Double.NaN, 0));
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

  private void evaluate(List<Individual> everyone, int number, Values settings) throws InterruptedException {
    var mutation = new Mutation(settings);
    var next = new AtomicInteger();
    var results = new Individual[everyone.size()];
    var running = new ArrayList<Future<?>>();
    for (int t = 0; t < Math.min(threads, results.length); t++) {
      running.add(
          workers.submit(
              () -> {
                for (int i = next.getAndIncrement(); i < results.length; i = next.getAndIncrement()) {
                  if (Thread.interrupted()) {
                    throw new InterruptedException();
                  }
                  results[i] = evaluate(everyone.get(i), number, settings, mutation);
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
          "Generation %d could not be evaluated: %s".formatted(number, e.getCause().getMessage()), e.getCause());
    } finally {
      next.set(results.length);
      running.forEach(f -> f.cancel(true));
    }
    for (int i = 0; i < results.length; i++) {
      everyone.set(i, results[i]);
    }
  }

  private Individual evaluate(Individual individual, int number, Values settings, Mutation mutation)
      throws InterruptedException {
    Individual now = individual;
    if (individual.born() == number) {
      now =
          new Individual(
              individual.id(),
              individual.parent(),
              number,
              child(config, mutation, individual.genome(), individual.id()),
              Double.NaN,
              Double.NaN,
              0);
    }
    double fitness = fitness(now.genome(), now.id(), number, settings);
    double costs =
        settings.number("neuronCost") * now.hidden()
            + settings.number("synapseCost") * now.genome().synapses().size();
    return now.evaluated(fitness, fitness - costs);
  }

  /** The offspring with this id. Always the same, so it can be made again if only the parent was saved. */
  static Genome child(RunConfig config, Mutation mutation, Genome parent, long id) {
    var random = Seeds.random(config.seed(), Seeds.MUTATION, id);
    Mirror mirror = config.network().mirror();
    return mirror == null ? mutation.mutate(parent, random) : mirror.full(mutation.mutate(mirror.half(parent), random));
  }

  private double fitness(Genome genome, long id, int number, Values settings) throws InterruptedException {
    var network = new Network(genome, rule);
    int trials = settings.whole("trials");
    double sum = 0;
    for (int t = 0; t < trials; t++) {
      if (Thread.interrupted()) {
        throw new InterruptedException();
      }
      sum += trial(network, trialSeed(config, number, id, t), settings.on("randomActivity"));
    }
    return sum / trials;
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
