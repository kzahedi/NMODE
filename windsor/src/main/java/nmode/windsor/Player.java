package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.SynapseMode;
import nmode.donnington.Trial;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Runs one network in its task, live, in a thread of its own. The methods hand over what to do and return at once; the
 * result is in the next {@link #frame}.
 */
final class Player implements AutoCloseable {
  static final double STEPS_PER_SECOND = 100;
  /** When the simulator is too slow for the speed, it does not try to make up for more than this. */
  private static final long LATE = 100_000_000;
  /** Steps are done in a row for at most this long, so that commands do not have to wait. */
  private static final long ROW = 20_000_000;

  private final LinkedBlockingQueue<Runnable> commands = new LinkedBlockingQueue<>();
  private final Thread thread;
  private final Traces traces = new Traces();
  private volatile Frame frame;
  private volatile Runnable listener = () -> {};
  private volatile boolean closed;

  // Only for the thread.
  private Subject subject;
  private Genome genome;
  private Pushed environment;
  private Trial trial;
  private long seed;
  private boolean playing;
  private double speed = 1;
  private long due;
  private String problem = "";

  Player() {
    thread = Thread.ofPlatform().daemon().name("player").start(this::work);
  }

  /** Called when something other than the time has changed, from the thread of the player. */
  void onChange(Runnable action) {
    listener = action;
  }

  /** The latest state, or null before the first network. */
  Frame frame() {
    return frame;
  }

  /** Sensors, then motors, then the outputs of all neurons. */
  Traces traces() {
    return traces;
  }

  /** Shows this network at its start. {@code changed} is the network with the changes made to it, or the same one. */
  void load(Subject newSubject, Genome changed) {
    command(
        () -> {
          release();
          subject = newSubject;
          genome = changed;
          seed = newSubject.seed();
          problem = "";
          environment = new Pushed(newSubject.task().create(newSubject.settings()));
          begin();
        });
  }

  void play() {
    command(
        () -> {
          if (trial != null && trial.finished()) {
            begin();
          }
          playing = trial != null;
          due = System.nanoTime();
        });
  }

  void pause() {
    command(() -> playing = false);
  }

  /** Pauses and makes one step. */
  void step() {
    command(
        () -> {
          playing = false;
          if (trial != null && !trial.finished()) {
            step(trial);
          }
        });
  }

  /** Back to the start with this seed. Whether it plays stays as it is. */
  void restart(long newSeed) {
    command(
        () -> {
          seed = newSeed;
          if (environment != null) {
            begin();
          }
        });
  }

  /** 1 is real time for the tasks with a clock. */
  void speed(double factor) {
    command(() -> speed = factor);
  }

  /** Pushes along with the first motor, in its units, until told otherwise. */
  void push(double force) {
    command(
        () -> {
          if (environment != null) {
            environment.push = force;
          }
        });
  }

  /** Changes bias, decay and weights of the running network to those of a genome with the same structure. */
  void change(Genome next) {
    command(
        () -> {
          if (trial != null) {
            apply(trial.network(), genome, next);
          }
          genome = next;
        });
  }

  static void apply(Network network, Genome before, Genome after) {
    for (int i = 0; i < after.neurons().size(); i++) {
      NeuronGene now = after.neurons().get(i);
      NeuronGene old = before.neurons().get(i);
      if (now.bias() != old.bias()) {
        network.setBias(i, now.bias());
      }
      if (now.kappa() != old.kappa()) {
        network.setKappa(i, now.kappa());
      }
    }
    for (int i = 0; i < after.synapses().size(); i++) {
      double now = after.synapses().get(i).strength();
      if (after.synapseMode() == SynapseMode.CONVENTIONAL && now != before.synapses().get(i).strength()) {
        network.setWeight(i, now);
      }
    }
  }

  /** Waits until everything asked for so far is done. */
  void settle() {
    var done = new CompletableFuture<Void>();
    commands.add(() -> done.complete(null));
    done.orTimeout(20, TimeUnit.SECONDS).join();
  }

  private void command(Runnable action) {
    commands.add(
        () -> {
          try {
            action.run();
          } catch (RuntimeException e) {
            fail(e);
          }
          publish();
          listener.run();
        });
  }

  private void begin() {
    trial = null;
    traces.start(0);
    // A new network, so that nothing of the last start is left.
    var network = new Network(genome);
    trial = new Trial(network, environment, seed, subject.randomActivity());
    problem = "";
    traces.start(trial.sensors().length + trial.motors().length + network.size());
    due = System.nanoTime();
  }

  private void fail(RuntimeException e) {
    trial = null;
    playing = false;
    problem = Words.problem(e);
  }

  private void work() {
    try {
      while (!closed) {
        Runnable command;
        if (playing && trial != null) {
          long wait = due - System.nanoTime();
          command = wait > 0 ? commands.poll(wait, TimeUnit.NANOSECONDS) : commands.poll();
        } else {
          command = commands.take();
        }
        if (command != null) {
          command.run();
        } else {
          advance();
        }
      }
    } catch (InterruptedException e) {
      // Closed.
    } finally {
      release();
    }
  }

  /** All steps that are due by now. */
  private void advance() {
    long start = System.nanoTime();
    long interval = (long) (1e9 / STEPS_PER_SECOND / speed);
    due = Math.max(due, start - LATE);
    try {
      while (due <= start && !trial.finished() && System.nanoTime() - start < ROW) {
        step(trial);
        due += interval;
      }
    } catch (RuntimeException e) {
      fail(e);
    }
    boolean ended = trial == null || trial.finished();
    playing &= !ended;
    publish();
    if (ended) {
      listener.run();
    }
  }

  private void step(Trial now) {
    now.step();
    traces.add(now.sensors(), now.motors(), outputs(now.network()));
  }

  private static double[] outputs(Network network) {
    double[] outputs = new double[network.size()];
    for (int i = 0; i < outputs.length; i++) {
      outputs[i] = network.output(i);
    }
    return outputs;
  }

  private void publish() {
    if (subject == null) {
      return;
    }
    if (trial == null) {
      frame =
          new Frame(
              genome, null, seed, false, 0, 0, false, new double[0], new double[0], new double[0], null, null, problem);
      return;
    }
    Network network = trial.network();
    double[] weights = null;
    if (genome.learningRule() != null) {
      weights = new double[genome.synapses().size()];
      for (int i = 0; i < weights.length; i++) {
        weights[i] = network.weight(i);
      }
    }
    frame =
        new Frame(
            genome, environment.spec(), seed, playing, trial.steps(), trial.fitness(), trial.finished(),
            trial.sensors(), trial.motors(), outputs(network), weights, PoleState.of(environment.inside.inner()), problem);
  }

  private void release() {
    trial = null;
    if (environment != null) {
      environment.close();
      environment = null;
    }
  }

  @Override
  public void close() {
    closed = true;
    thread.interrupt();
    try {
      thread.join(2000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
