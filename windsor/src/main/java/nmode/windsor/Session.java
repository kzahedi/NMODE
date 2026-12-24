package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.donnington.Environment;
import nmode.donnington.Spec;
import nmode.donnington.Experiments;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import nmode.wallingford.Evolution;
import nmode.wallingford.ModulePlan;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder;
import nmode.wallingford.RunFolder.Entry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * What all parts of the window share: the runs, the selected run and individual, the network in Run. Only for the
 * thread of the window; whatever takes time happens in other threads and comes back through {@code window}.
 */
final class Session implements AutoCloseable {
  /** The parts of the window. A part without a view has no tab. */
  enum Mode {
    EVOLVE("Evolve"),
    RUN("Run"),
    ANALYSE("Analyse");

    final String label;

    Mode(String label) {
      this.label = label;
    }
  }

  /** The selected individual, as it was in one generation. */
  record Pick(RunItem item, Entry entry) {}

  record Picked(Pick pick, Genome genome) {}

  private record Fit(Task task, Values settings) {}

  private static final int REMEMBERED = 50;
  /** Between two updates of the plots and the table. */
  private static final long UPDATE = 100;

  final ObjectProperty<Mode> mode = new SimpleObjectProperty<>(Mode.EVOLVE);
  final ObservableList<RunItem> items = FXCollections.observableArrayList();
  /** The selected run, or null. */
  final ObjectProperty<RunItem> item = new SimpleObjectProperty<>();
  /** Whether Evolve shows the form for a new experiment. */
  final BooleanProperty setup = new SimpleBooleanProperty(true);
  /** Settings that the next experiment should begin with, or null. */
  final ObjectProperty<RunConfig> template = new SimpleObjectProperty<>();
  /** Whether the plan of the modules is open. Only while {@link #setup} is on. */
  final BooleanProperty planning = new SimpleBooleanProperty();
  /** Opens the plan of the new experiment. */
  Runnable openPlan = () -> {};
  /** Chooses the picture of the run: fitness, neurons, synapses, behaviour or family. Fails with another word. */
  Consumer<String> showPicture = name -> {};
  /** Shows new settings of the run that were not typed into the window. */
  Runnable showSettings = () -> {};
  final ObjectProperty<Pick> pick = new SimpleObjectProperty<>();
  /** The same with its network. It comes a little later, because the network may have to be read. */
  final ObjectProperty<Picked> picked = new SimpleObjectProperty<>();
  /** Whether the best individual of the latest generation is always the selected one. */
  final BooleanProperty follow = new SimpleBooleanProperty(true);
  /** The network in Run, or null. */
  final ObjectProperty<Subject> subject = new SimpleObjectProperty<>();
  /** Whether a new run is being made. */
  final BooleanProperty starting = new SimpleBooleanProperty();
  final StringProperty message = new SimpleStringProperty("");
  /** Counts up whenever something in one of the runs has changed. */
  final IntegerProperty news = new SimpleIntegerProperty();
  /** Counts up whenever the network in Run was changed from outside Run. */
  final IntegerProperty edited = new SimpleIntegerProperty();
  final Player player = new Player();
  final Analysis analysis;
  final Path folder;
  int threads;

  private final Function<String, Task> tasks;
  private final Executor window;
  private final ExecutorService files =
      Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("files").factory());
  private final Later update;
  private final Map<Genome, Edits> edits =
      new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Genome, Edits> eldest) {
          return size() > REMEMBERED;
        }
      };
  private Edits current;
  /** The last one that was selected. Reading the networks of others is a waste of time. */
  private volatile Pick newest;
  private Pick shown;
  /** The files with experiments that "New experiment" offers. */
  Experiments experiments = new Experiments(Experiments.usualFolder());
  /** Whether Run keeps its network from a file until someone selects an individual. */
  private boolean pinned;
  private boolean looking;

  /**
   * @param folder where new runs are made
   * @param window runs something in the thread of the window
   */
  Session(Path folder, int threads, Function<String, Task> tasks, Executor window) {
    this.folder = folder;
    this.threads = threads;
    this.tasks = tasks;
    this.window = window;
    update = new Later(window, UPDATE, this::update);
    analysis = new Analysis(threads, window);
    mode.addListener((o, a, b) -> showPick());
    follow.addListener((o, a, b) -> followBest());
  }

  /** Does something slow in another thread and goes on with the result in the thread of the window. */
  <T> void away(Callable<T> work, Consumer<T> then, Consumer<String> failed) {
    try {
      files.execute(
          () -> {
            try {
              T result = work.call();
              window.execute(() -> then.accept(result));
            } catch (Exception | OutOfMemoryError e) {
              window.execute(() -> failed.accept(Words.problem(e)));
            }
          });
    } catch (RejectedExecutionException e) {
      // The window is closing.
    }
  }

  /** Fills the list with the runs in the folder and selects the newest. */
  void findRuns() {
    findRuns(folder);
  }

  /** The same with another folder. Gives how many runs are in it. */
  CompletableFuture<Integer> findRuns(Path in) {
    var done = new CompletableFuture<Integer>();
    away(
        () -> RunItem.in(in, tasks),
        found -> {
          for (RunItem each : found) {
            if (known(each.path) == null) {
              place(each);
            }
          }
          if (item.get() == null && !items.isEmpty()) {
            select(items.getFirst());
          }
          done.complete(found.size());
        },
        problem -> {
          say(problem);
          done.completeExceptionally(new IllegalArgumentException(problem));
        });
    return done;
  }

  /** Shows what other programs have added to the open runs. Call it now and then. */
  void look() {
    if (looking) {
      return; // Long runs take a while to read.
    }
    List<RunController> open = items.stream().map(i -> i.run).filter(Objects::nonNull).toList();
    looking = true;
    away(
        () -> {
          open.forEach(RunController::look);
          return true;
        },
        done -> looking = false,
        problem -> looking = false);
  }

  /** Keeps the list in the order of the starts. */
  private void place(RunItem next) {
    int at = 0;
    while (at < items.size() && RunItem.NEWEST_FIRST.compare(items.get(at), next) <= 0) {
      at++;
    }
    items.add(at, next);
  }

  private RunItem known(Path path) {
    Path wanted = path.toAbsolutePath().normalize();
    for (RunItem each : items) {
      if (each.path.toAbsolutePath().normalize().equals(wanted)) {
        return each;
      }
    }
    return null;
  }

  /** Adds a run from anywhere. */
  CompletableFuture<RunItem> openRun(Path path) {
    RunItem there = known(path);
    if (there != null) {
      return select(there);
    }
    var done = new CompletableFuture<RunItem>();
    away(
        () -> RunItem.read(path, tasks),
        found -> {
          place(found);
          select(found).whenComplete((item, e) -> finish(done, item, e));
        },
        problem -> {
          say(problem);
          done.completeExceptionally(new IllegalArgumentException(problem));
        });
    return done;
  }

  private static <T> void finish(CompletableFuture<T> future, T result, Throwable problem) {
    if (problem == null) {
      future.complete(result);
    } else {
      future.completeExceptionally(problem);
    }
  }

  CompletableFuture<RunItem> select(RunItem next) {
    setup.set(false);
    pinned = false;
    item.set(next);
    follow.set(true);
    return load(next)
        .whenComplete(
            (there, e) -> {
              if (e == null) {
                followBest();
              }
              changed();
            });
  }

  /** Reads a run in the list if that has not happened yet, without selecting it. */
  CompletableFuture<RunItem> load(RunItem item) {
    if (item.run != null) {
      return CompletableFuture.completedFuture(item);
    }
    var done = new CompletableFuture<RunItem>();
    away(
        () -> RunController.open(item.path, tasks),
        run -> {
          if (item.run != null) {
            run.close(); // Asked for twice before it was there.
          } else {
            use(item, run);
          }
          done.complete(item);
        },
        problem -> {
          item.problem = problem;
          done.completeExceptionally(new IllegalArgumentException(problem));
        });
    return done;
  }

  private void use(RunItem of, RunController run) {
    of.run = run;
    run.onChange(update::request);
  }

  /** Makes a new run and starts it. */
  CompletableFuture<RunItem> create(Path path, RunConfig config, int until, Consumer<String> failed) {
    int with = threads;
    var done = new CompletableFuture<RunItem>();
    starting.set(true);
    away(
        () -> RunController.create(path, config, tasks, with),
        run -> {
          starting.set(false);
          RunItem next = RunItem.of(run);
          use(next, run);
          run.start(until, with);
          place(next);
          select(next);
          done.complete(next);
        },
        problem -> {
          starting.set(false);
          failed.accept(problem);
          done.completeExceptionally(new IllegalArgumentException(problem));
        });
    return done;
  }

  /** The sensors and motors of a robot. The simulator has to start for that. */
  void robot(Task task, Values values, Consumer<Spec> then, Consumer<String> failed) {
    away(
        () -> {
          try (Environment environment = task.create(values)) {
            return environment.spec();
          }
        },
        then, failed);
  }

  /** The plan of a run with the networks of its best individual. */
  void modulesOf(Path run, Consumer<ModulePlan> then, Consumer<String> failed) {
    away(
        () -> {
          try (RunFolder folder = RunFolder.open(run, tasks)) {
            return folder.bestModules();
          }
        },
        then, failed);
  }

  /** Begins a new experiment with these settings. */
  void like(RunConfig config) {
    mode.set(Mode.EVOLVE);
    setup.set(true);
    template.set(null); // So that the same one counts again.
    template.set(config);
  }

  /** The settings in a file like {@code config.json}. */
  CompletableFuture<RunConfig> settingsIn(Path file) {
    var done = new CompletableFuture<RunConfig>();
    away(
        () -> RunFolder.readConfig(Files.readString(file), file.toString(), tasks), done::complete,
        problem -> done.completeExceptionally(new IllegalArgumentException(problem)));
    return done;
  }

  /** The selected run if it is open, or null. */
  RunController run() {
    return item.get() == null ? null : item.get().run;
  }

  private void update() {
    followBest();
    changed();
  }

  private void changed() {
    news.set(news.get() + 1);
  }

  private void followBest() {
    // In Run, the network must not be replaced while someone looks at it, unless it is one of another run.
    boolean free = mode.get() == Mode.EVOLVE || pick.get() == null || pick.get().item() != item.get();
    if (follow.get() && free && run() != null && !run().latest().isEmpty()) {
      choose(new Pick(item.get(), History.fittest(run().latest())));
    }
  }

  /** Selects an individual and stops following the best. */
  void pick(Entry entry) {
    pinned = false;
    follow.set(false);
    choose(new Pick(item.get(), entry));
  }

  /** Opens the selected individual in Run or Analyse. */
  void openPick(Mode in) {
    pinned = false;
    mode.set(in);
    showPick();
  }

  private void choose(Pick next) {
    if (next.equals(pick.get())) {
      return;
    }
    pick.set(next);
    newest = next;
    away(
        () -> next == newest ? next.item().run.genome(next.entry().id()) : null,
        genome -> {
          if (next == pick.get()) {
            picked.set(new Picked(next, genome));
            showPick();
          }
        },
        this::say);
  }

  /** Puts the selected individual into Run and Analyse, as soon as both are there. */
  private void showPick() {
    Pick now = pick.get();
    Picked there = picked.get();
    if (pinned || mode.get() == Mode.EVOLVE || now == null || now == shown || there == null || there.pick() != now) {
      return;
    }
    if (shown != null && shown.item() == now.item() && same(shown.entry(), now.entry())) {
      return;
    }
    shown = now;
    Entry entry = now.entry();
    RunConfig config = now.item().run.config();
    show(
        new Subject(
            "Individual " + entry.id(),
            "Evolved in " + now.item().name + ", fitness " + Words.number(entry.fitness(), 2) + " in generation "
                + entry.generation(),
            there.genome(),
            config.task(),
            config.taskAt(entry.generation()),
            config.evolutionAt(entry.generation()).on("randomActivity"),
            Evolution.trialSeed(config, entry.generation(), entry.id(), 0),
            "as in generation " + entry.generation()));
  }

  private static boolean same(Entry a, Entry b) {
    return a.id() == b.id() && a.generation() == b.generation();
  }

  /** Runs this network. Changes made to it earlier are still there. */
  void show(Subject next) {
    current = edits.computeIfAbsent(next.genome(), Edits::new);
    player.load(next, current.now());
    subject.set(next);
  }

  /** The changes to the network in Run, or null if there is none. */
  Edits edits() {
    return current;
  }

  /** Changes several values of the network in Run and starts it from the beginning. */
  void runLike(Genome changed) {
    current.all(changed);
    player.change(changed);
    player.restart(subject.get().seed());
    player.play();
    edited.set(edited.get() + 1);
    mode.set(Mode.RUN);
  }

  /**
   * The names of the neurons with those of the simulator, as soon as it has started.
   *
   * @param then not called if there is another network by then
   */
  void names(Consumer<String[]> then) {
    Subject now = subject.get();
    away(
        () -> {
          player.settle();
          Frame frame = player.frame();
          return NeuronNames.of(now.genome(), frame == null ? null : frame.spec());
        },
        names -> {
          if (subject.get() == now) {
            then.accept(names);
          }
        },
        problem -> {});
  }

  /** Runs a network from a file, in the present task if it fits, otherwise in the first task that does. */
  void openNetwork(Path file) {
    var candidates = new ArrayList<Fit>();
    if (subject.get() != null) {
      candidates.add(new Fit(subject.get().task(), subject.get().settings()));
    }
    if (run() != null) {
      candidates.add(new Fit(run().config().task(), run().config().taskSettings()));
    }
    away(
        () -> {
          Genome genome = NetworkFiles.read(file);
          Fit fit = fitting(genome, candidates);
          return new Subject(
              file.getFileName().toString(), "From the folder " + file.toAbsolutePath().getParent().getFileName(),
              genome, fit.task(), fit.settings(), true, 1, "1");
        },
        next -> {
          pinned = true;
          shown = null;
          show(next);
          if (mode.get() == Mode.EVOLVE) {
            mode.set(Mode.RUN);
          }
        },
        this::say);
  }

  private static Fit fitting(Genome genome, List<Fit> candidates) {
    Task pole = Tasks.named("pole");
    for (String speeds : List.of("true", "false")) {
      for (int segments = 1; segments <= 10; segments++) {
        candidates.add(
            new Fit(
                pole, new Values(pole.parameters(), Map.of("segments", "" + segments, "speeds", speeds))));
      }
    }
    for (Fit each : candidates) {
      try (Environment environment = each.task().create(each.settings())) {
        if (NeuronNames.fit(genome, environment.spec())) {
          return each;
        }
      } catch (RuntimeException e) {
        // Then the next one.
      }
    }
    return candidates.getFirst();
  }

  /** Writes something to a file. */
  interface Writing {
    void to(Path file) throws IOException;
  }

  /** Writes the network in Run with its changes. */
  void save(Path file) {
    Genome genome = edits().now();
    save(file, to -> NetworkFiles.write(genome, to));
  }

  void save(Path file, Writing writing) {
    away(
        () -> {
          if (Files.isDirectory(file)) {
            throw new IOException(file + " is a folder");
          }
          writing.to(file);
          return file;
        },
        done -> say("Saved " + done.getFileName()),
        problem -> say("Not saved. " + problem));
  }

  void say(String text) {
    message.set("");
    message.set(text);
  }

  /** Stops everything and waits for the last files. */
  @Override
  public void close() {
    update.close();
    analysis.close();
    newest = null;
    files.shutdown();
    try {
      files.awaitTermination(5, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    player.close();
    items.stream().filter(i -> i.run != null).toList().parallelStream().forEach(i -> i.run.close());
  }
}
