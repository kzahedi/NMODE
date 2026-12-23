package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.donnington.Task;
import nmode.donnington.Trait;
import nmode.donnington.Values;
import nmode.wallingford.Evolution;
import nmode.wallingford.Generation;
import nmode.wallingford.Individual;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder;
import nmode.wallingford.RunFolder.Entry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * One run on disk: shows what is there and lets the evolution go on, in a thread of its own. All methods can be called
 * from any thread, and none of them waits for the evolution, except {@link #close}.
 */
final class RunController implements AutoCloseable {
  enum State {
    /** Only the folder. The evolution is not in memory. */
    STOPPED,
    RUNNING,
    /** Finishes the present generation first. */
    PAUSING,
    PAUSED,
    STOPPING,
    /** Stopped by a problem. It can go on from the last complete generation. */
    FAILED;

    boolean busy() {
      return this == RUNNING || this == PAUSING || this == STOPPING;
    }
  }

  private static final long PATIENCE = 20_000;

  private final RunFolder folder;
  private final History history = new History();
  private volatile RunConfig config;
  private volatile List<Entry> latest = List.of();
  /** The latest generation with its networks, if it was made here. */
  private volatile Generation generation;

  private volatile Runnable listener = () -> {};
  /** While it is in memory. */
  private volatile Evolution evolving;

  // Guarded by this.
  private State state = State.STOPPED;
  private String problem = "";
  private int until;
  private Values wanted;
  private Values wantedTask;
  private Evolution ready;
  private Thread worker;
  /** The worker while it makes a generation. It must not be interrupted while it writes files. */
  private Thread evaluating;
  private boolean closed;

  /** The age of the checkpoint at the last {@link #look}. Guarded by the folder. */
  private FileTime seen;
  private volatile boolean elsewhere;

  private RunController(RunFolder folder, RunConfig config, Evolution ready) {
    this.folder = folder;
    this.config = config;
    this.ready = ready;
  }

  /** Makes the folder for a new run. A wrong setting is found here, before there is a folder. */
  static RunController create(Path path, RunConfig config, Function<String, Task> tasks, int threads)
      throws IOException {
    var evolution = new Evolution(config, threads);
    try {
      return new RunController(RunFolder.create(path, config, tasks), config, evolution);
    } catch (IOException | RuntimeException e) {
      evolution.close();
      throw e;
    }
  }

  /** Reads a run, whoever wrote it. */
  static RunController open(Path path, Function<String, Task> tasks) throws IOException {
    RunFolder folder = RunFolder.open(path, tasks);
    var run = new RunController(folder, folder.config(), null);
    run.readNew();
    return run;
  }

  /** Reads the generations that are in the folder but not yet in the history. */
  private void readNew() throws IOException {
    int known = history.generations();
    var everyone = new ArrayList<Entry>();
    try {
      folder.forEachIndividual(
          entry -> {
            if (entry.generation() <= known) {
              return;
            }
            if (!everyone.isEmpty() && everyone.getFirst().generation() != entry.generation()) {
              show(everyone);
              everyone.clear();
            }
            everyone.add(entry);
          });
      if (!everyone.isEmpty()) {
        show(everyone);
      }
    } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
      throw new IOException(path().resolve("individuals.csv") + " is damaged: " + e.getMessage(), e);
    }
  }

  /**
   * Shows what another program has added to the run since the last look. Does nothing while the run is used here. Has to
   * read files, so not for the thread of the window.
   */
  void look() {
    synchronized (folder) {
      synchronized (this) {
        if (worker != null || ready != null || closed) {
          return;
        }
      }
      boolean used = folder.inUse();
      synchronized (this) {
        if (used && state == State.FAILED) {
          state = State.STOPPED; // The reason was the other program, and that is shown now.
          problem = "";
        }
      }
      boolean changed = used != elsewhere;
      elsewhere = used;
      try {
        FileTime now = Files.getLastModifiedTime(path().resolve("checkpoint.json")); // Written last.
        if (!now.equals(seen)) {
          int before = history.generations();
          readNew();
          config = folder.config();
          seen = now;
          changed |= history.generations() != before;
        }
      } catch (IOException e) {
        // No generation yet, or it is just being written. The next look comes soon.
      }
      if (!changed) {
        return;
      }
    }
    listener.run();
  }

  private void show(List<Entry> everyone) {
    history.add(everyone);
    latest = List.copyOf(everyone);
  }

  /** Called after every change, from the thread that made it. */
  void onChange(Runnable action) {
    listener = action;
  }

  /** Starts or goes on, and pauses after this generation. */
  void start(int last, int threads) {
    synchronized (this) {
      if (closed || state == State.STOPPING) {
        return;
      }
      until = last;
      problem = "";
      state = State.RUNNING;
      if (worker == null) {
        worker = Thread.ofPlatform().daemon().name("run " + folder.path().getFileName()).start(() -> work(threads));
      }
      notifyAll();
    }
    listener.run();
  }

  /** Pauses after the present generation. */
  void pause() {
    synchronized (this) {
      if (state != State.RUNNING) {
        return;
      }
      state = State.PAUSING;
    }
    listener.run();
  }

  /** Ends the evolution without finishing the present generation. {@link #start} goes on from the folder. */
  void stop() {
    synchronized (this) {
      if (worker == null) {
        return;
      }
      state = State.STOPPING;
      if (evaluating != null) {
        evaluating.interrupt();
      }
      notifyAll();
    }
    listener.run();
  }

  /** New settings from the next generation on, also if that is made only after a pause. */
  void change(Values settings) {
    synchronized (this) {
      wanted = settings;
    }
    listener.run();
  }

  /** The same for the task. */
  void changeTask(Values settings) {
    synchronized (this) {
      wantedTask = settings;
    }
    listener.run();
  }

  /** The settings of the task for the next generation. */
  Values taskSettings() {
    synchronized (this) {
      return wantedTask != null ? wantedTask : config.taskAt(history.generations() + 1);
    }
  }

  /** What the traits of the latest generation mean. */
  List<Trait> traits() {
    return config.task().traits(config.taskAt(Math.max(1, history.generations())));
  }

  /** The settings for the next generation. */
  Values settings() {
    synchronized (this) {
      return wanted != null ? wanted : config.evolutionAt(history.generations() + 1);
    }
  }

  private void work(int threads) {
    Throwable failure = null;
    try (Evolution evolution = evolution(threads)) {
      evolving = evolution;
      while (next(evolution)) {
        Generation made;
        try {
          made = evolution.next();
        } finally {
          synchronized (this) {
            evaluating = null;
            Thread.interrupted(); // A stop that came too late must not disturb the writing.
          }
        }
        synchronized (folder) {
          folder.append(made, evolution);
        }
        config = evolution.config();
        generation = made;
        show(History.entries(made));
        listener.run();
      }
    } catch (InterruptedException e) {
      // Stopped in the middle of a generation, which is lost. The folder has the one before.
    } catch (Throwable e) {
      failure = e;
    }
    evolving = null;
    release();
    synchronized (this) {
      worker = null;
      state = failure == null ? State.STOPPED : State.FAILED;
      problem = failure == null ? "" : Words.problem(failure);
      notifyAll();
    }
    listener.run();
  }

  private Evolution evolution(int threads) throws IOException {
    synchronized (this) {
      if (ready != null) {
        Evolution first = ready;
        ready = null;
        return first;
      }
    }
    synchronized (folder) {
      Evolution evolution = folder.resume(threads);
      if (evolution.state().generation() > history.generations()) {
        try {
          readNew(); // Another program has gone on with the run since it was opened here.
        } catch (IOException | RuntimeException e) {
          evolution.close();
          throw e;
        }
      }
      config = evolution.config();
      return evolution;
    }
  }

  /** Other programs may go on with the run now. */
  private void release() {
    synchronized (folder) {
      try {
        folder.close();
      } catch (IOException e) {
        // Then the lock ends with the program.
      }
    }
  }

  /** Not under the lock of this, because simulators may have to start. */
  private void applyChanges(Evolution evolution) {
    int following = evolution.state().generation() + 1;
    Values oldTask = evolution.config().taskAt(following);
    Values old = evolution.config().evolutionAt(following);
    Values task;
    Values settings;
    synchronized (this) {
      task = wantedTask;
      settings = wanted;
    }
    try {
      boolean changed = task != null && !task.equals(oldTask) || settings != null && !settings.equals(old);
      if (changed) {
        evolution.change(task != null ? task : oldTask, settings != null ? settings : old);
      }
    } finally {
      synchronized (this) {
        config = evolution.config();
        // Someone may have changed them again in the meantime.
        wantedTask = wantedTask == task ? null : wantedTask;
        wanted = wanted == settings ? null : wanted;
      }
    }
  }

  /** Waits while the run is paused. Returns whether to make another generation. */
  private boolean next(Evolution evolution) throws InterruptedException {
    synchronized (this) {
      if (state == State.PAUSING || state == State.RUNNING && evolution.state().generation() >= until) {
        state = State.PAUSED;
      }
    }
    if (state() == State.PAUSED) {
      listener.run();
    }
    synchronized (this) {
      while (state == State.PAUSED) {
        wait();
      }
    }
    applyChanges(evolution);
    synchronized (this) {
      if (state == State.STOPPING) {
        return false;
      }
      evaluating = Thread.currentThread();
      return true;
    }
  }

  /** Whether another program evolves this run, as of the last {@link #look}. */
  boolean elsewhere() {
    return elsewhere;
  }

  /** How far the present generation is, or null if none is being made here. */
  Evolution.Progress progress() {
    Evolution now = evolving;
    return now == null ? null : now.progress();
  }

  synchronized State state() {
    return state;
  }

  /** The generation after which it pauses, or 0 if it has not been started here. */
  synchronized int until() {
    return until;
  }

  /** Why it failed, or empty. */
  synchronized String problem() {
    return problem;
  }

  History history() {
    return history;
  }

  /** With all changes so far. */
  RunConfig config() {
    return config;
  }

  /** Everyone in the latest generation, the best after costs first. Empty before the first one. */
  List<Entry> latest() {
    return latest;
  }

  Path path() {
    return folder.path();
  }

  /** The network of anyone in the run. May have to read the folder, so not for the thread of the window. */
  Genome genome(long id) throws IOException {
    Generation now = generation;
    if (now != null) {
      for (Individual i : now.individuals()) {
        if (i.id() == id) {
          return i.genome();
        }
      }
    }
    synchronized (folder) {
      return folder.genome(id);
    }
  }

  /** Stops and waits until the last file is written. */
  @Override
  public void close() {
    Thread running;
    synchronized (this) {
      closed = true;
      if (ready != null) {
        ready.close();
        ready = null;
        release();
      }
      running = worker;
    }
    stop();
    if (running != null) {
      try {
        running.join(PATIENCE);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }
}
