package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.LearningRule;
import nmode.cholsey.LearningRules;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import nmode.donnington.Parameter;
import nmode.donnington.Experiments;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import nmode.wallingford.EvolutionSettings;
import nmode.wallingford.Mirror;
import nmode.wallingford.ModulePlan;
import nmode.wallingford.NetworkPlan;
import nmode.wallingford.PlanEditor;
import nmode.wallingford.RunConfig;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

/** Everything a new experiment needs, except for the settings of the evolution, which are beside it. */
final class SetupView extends BorderPane {
  private static final double WIDTH = 340;
  private static final String NO_RULE = "None";

  /** How the networks are built. */
  private enum Build {
    WHOLE("One network"),
    MODULES("Modules");

    final String label;

    Build(String label) {
      this.label = label;
    }
  }

  private static final List<Parameter> RUN =
      List.of(
          Parameter.whole("seed", "The same seed and settings give the same run", Long.MIN_VALUE, Long.MAX_VALUE, 1),
          Parameter.whole("generations", "Pauses after this many. It can go on later", 1, Integer.MAX_VALUE, 200),
          Parameter.whole(
              "threads", "How many cores to use. The result does not depend on it", 1, 1000, 1),
          Parameter.file(
              "firstNetwork", "Begins with this .json or .xml file, and its kind replaces the choices above. Empty: no hidden neurons", ""));

  private final Session session;
  private final Form evolution;
  private final Form run = new Form(RUN);
  private final Map<Task, Form> settings = new HashMap<>();
  private final FlowPane own = new FlowPane(8, 8);
  /** The file of the chosen experiment, or null. */
  private Path file;
  private final TextField newName = Ui.field(140);
  private final ObjectProperty<Task> task = new SimpleObjectProperty<>(Tasks.all().getFirst());
  private final ObjectProperty<Transfer> transfer = new SimpleObjectProperty<>(Transfer.TANH);
  private final ObjectProperty<SynapseMode> synapses = new SimpleObjectProperty<>(SynapseMode.CONVENTIONAL);
  private final ObjectProperty<String> rule = new SimpleObjectProperty<>(NO_RULE);
  private final ObjectProperty<Build> build = new SimpleObjectProperty<>(Build.WHOLE);
  private final ModulesView modules;
  private final PlanMap picture;
  private final Label planFacts = Ui.label("", "soft");
  private final Button openPlan = Ui.button("Open the plan", "plain", this::openPlan);
  /** The modules, or null as long as nobody has opened the plan. */
  private PlanEditor plan;
  /** From settings that were filled in. This page cannot change it. */
  private Mirror mirror;
  private final Label mirrored = Ui.label("Both sides share one controller, as in the settings you began with", "help");
  private final TextField folder = Ui.field(200);
  private final VBox taskColumn = new VBox(14);
  private final Label problem = Ui.label("", "problem");
  private final Button start = Ui.button("Start", "main", this::start);

  SetupView(Session session, Theme theme, Form evolution, ModulesView modules) {
    this.session = session;
    this.evolution = evolution;
    this.modules = modules;
    picture = new PlanMap(theme, WIDTH, 150, true, null, null);
    picture.setMinHeight(150);
    for (Task each : Tasks.all()) {
      settings.put(each, new Form(each.parameters()));
    }
    run.fill(run.values().with("threads", Integer.toString(session.threads)));

    HBox.setHgrow(folder, Priority.ALWAYS);
    var place =
        new VBox(
            3, Ui.label("Folder", "dial-name"), Ui.row(8, folder, Ui.button("Choose", "plain", this::choose)),
            Ui.label("Everything about the run is written here", "help"));
    var ruleNames = new ArrayList<String>(List.of(NO_RULE));
    LearningRules.all().stream().map(LearningRule::name).forEach(ruleNames::add);
    var parts =
        new VBox(
            8, picture, planFacts, openPlan,
            Ui.label("Small networks that evolve once and can be built in several times, for example one leg on both sides", "help"));
    var whole =
        new VBox(
            14,
            chosen("Synapses", "Dynamic ones get their weight from both neurons, and a learning rule can change it",
                Ui.choice(synapses, s -> Words.label(s.name()), List.of(SynapseMode.values()))),
            chosen("Learning rule", "Works only with dynamic synapses", Ui.choice(rule, Words::rule, ruleNames)),
            new FormView(List.of(run.field("firstNetwork"))), mirrored);
    var networks =
        new VBox(
            14,
            Ui.label("Networks", "heading"),
            Ui.choice(build, b -> b.label, List.of(Build.values())),
            parts,
            chosen("Transfer function", "Of hidden and output neurons",
                Ui.choice(transfer, t -> t == Transfer.TANH ? "tanh" : "Sigmoid", List.of(Transfer.values()))),
            whole,
            Ui.label("Run", "heading"),
            place,
            new FormView(List.of(run.field("generations"), run.field("seed"), run.field("threads"))));
    for (VBox column : List.of(taskColumn, networks)) {
      column.setPrefWidth(WIDTH);
      column.setMaxWidth(WIDTH);
    }
    var beside = new HBox(48);
    var below = new VBox(28);
    var columns = new StackPane(beside, below);
    columns.setAlignment(Pos.TOP_LEFT);
    // Side by side only if both fit.
    Runnable arrange =
        () -> {
          boolean wide = getWidth() == 0 || getWidth() > 2 * WIDTH + 110;
          beside.getChildren().clear();
          below.getChildren().clear();
          (wide ? beside : below).getChildren().addAll(taskColumn, networks);
        };
    arrange.run();
    widthProperty().addListener((o, a, b) -> arrange.run());
    var page =
        Ui.column(
            20, "page",
            new VBox(4, Ui.label("New experiment", "title"),
                Ui.label("Evolves networks for a task. The parameters at the right can also be changed later.", "soft")),
            experiments(),
            examples(),
            Ui.choice(task, t -> Words.label(t.name()), Tasks.all()),
            columns);
    var scroll = Ui.scroll(page);
    scroll.getStyleClass().add("ground");
    setCenter(scroll);
    var foot = Ui.row(16, start, problem);
    HBox.setHgrow(problem, Priority.ALWAYS);
    foot.getStyleClass().add("start");
    setBottom(foot);

    Runnable showBuild =
        () -> {
          Ui.show(parts, build.get() == Build.MODULES);
          Ui.show(whole, build.get() == Build.WHOLE);
          Ui.show(mirrored, mirror != null);
          showPlan();
        };
    build.addListener((o, a, b) -> showBuild.run());
    session.planning.addListener((o, a, b) -> {
      if (!b) {
        plan = modules.plan();
        showPlan();
      }
    });
    session.openPlan = () -> {
      build.set(Build.MODULES);
      openPlan();
    };
    session.template.addListener((o, a, b) -> {
      if (b != null) {
        use(b);
        showBuild.run();
      }
    });
    showBuild.run();
    task.addListener((o, a, b) -> {
      if (Tasks.all().contains(b)) {
        file = null;
      }
      showExperiments();
      plan = null; // It belongs to the robot.
      mirror = null;
      showBuild.run();
      showTask();
    });
    showTask();
    session.setup.addListener(
        (o, a, b) -> {
          if (b) {
            suggestFolder();
            showExperiments();
          }
        });
    suggestFolder();
    say("");
  }

  private PlanEditor proposed(List<String> sensors, List<String> motors) {
    List<String> parts = task.get().modules();
    return parts.isEmpty()
        ? PlanEditor.propose(sensors, motors, PlanEditor.Proposal.PAIRS)
        : PlanEditor.propose(sensors, motors, parts);
  }

  // ---- Experiments in files of their own

  private VBox experiments() {
    newName.setPromptText("Name, like Avoid");
    showExperiments();
    return new VBox(
        6, Ui.label("Your experiments", "dial-name"), own,
        Ui.row(
            8, newName, Ui.button("Begin with a robot", "plain", this::begin), Ui.button("Open a file", "plain", this::openFile)),
        Ui.label(
            "Each is one Java file in " + session.experiments.folder() + ". It says what counts as good; NMODE does the rest", "help"));
  }

  private void showExperiments() {
    own.getChildren().clear();
    for (Path each : session.experiments.files()) {
      own.getChildren().add(Ui.button(Experiments.name(each), each.equals(file) || Experiments.name(each).equals(task.get().name()) ? "main" : "plain", () -> take(each)));
    }
    if (own.getChildren().isEmpty()) {
      own.getChildren().add(Ui.label("None yet", "soft"));
    }
  }

  /** Compiles the file if it has changed, and shows its settings. Values that someone has typed stay if they still exist. */
  private void take(Path each) {
    say("");
    try {
      Task next = Experiments.from(each);
      boolean same = next == task.get();
      Form before = task.get().name().equals(next.name()) ? settings.get(task.get()) : null;
      file = each;
      if (!same) {
        // Its own standard values can have changed too.
        Form form = new Form(next.parameters());
        if (before != null) {
          for (Form.Field old : before.fields()) {
            Form.Field now = form.field(old.parameter.name());
            if (now != null && old.changed.get()) {
              now.text.set(old.text.get());
            }
          }
        }
        settings.put(next, form);
        task.set(next);
        if (before == null) {
          evolution.type(EvolutionSettings.of(next, Map.of()));
          build.set(next.modules().isEmpty() ? Build.WHOLE : Build.MODULES);
        }
      }
      showExperiments();
    } catch (IllegalArgumentException | IllegalStateException e) {
      say(Words.problem(e));
    }
  }

  private void openFile() {
    var chooser = new FileChooser();
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Experiments", "*.java"));
    File chosen = chooser.showOpenDialog(getScene().getWindow());
    if (chosen != null) {
      take(chosen.toPath());
    }
  }

  private void begin() {
    say("");
    var chooser = new FileChooser();
    chooser.setTitle("The YARS file of the robot");
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Robots of YARS", "*.json", "*.xml"));
    File robot = chooser.showOpenDialog(getScene().getWindow());
    if (robot == null) {
      return;
    }
    String name = newName.getText().strip();
    String yars =
        settings.values().stream().filter(f -> f.field("executable") != null).map(f -> f.field("executable").text.get().strip())
            .filter(t -> !t.isEmpty()).findFirst().orElse("");
    session.away(
        () -> session.experiments.begin(name, robot.toPath(), yars),
        made -> {
          newName.clear();
          take(made);
          say("Now write what counts as good in " + made);
        },
        this::say);
  }

  private VBox examples() {
    var buttons = new FlowPane(8, 8);
    try {
      for (Examples.Example each : Examples.all(Tasks::named)) {
        buttons.getChildren().add(Ui.button(each.name(), "plain", () -> use(each.config())));
      }
    } catch (IOException e) {
      session.say(Words.problem(e));
    }
    return new VBox(
        6, Ui.label("Ready settings", "dial-name"), buttons,
        Ui.label("Fill in everything on this page and at the right with values that work well for this task", "help"));
  }

  /** Types a configuration into all forms. The folder, the length and the threads stay. */
  void use(RunConfig config) {
    say("");
    settings.computeIfAbsent(config.task(), t -> new Form(t.parameters())).type(config.taskSettings());
    file = null;
    task.set(config.task());
    transfer.set(config.network().transfer());
    synapses.set(config.network().synapseMode());
    rule.set(config.network().learningRule() == null ? NO_RULE : config.network().learningRule());
    run.field("firstNetwork").set("");
    // After the task, because another one clears them.
    mirror = config.network().mirror();
    Ui.show(mirrored, mirror != null);
    plan = config.network().modules() == null ? null : PlanEditor.of(config.network().modules());
    build.set(plan == null ? Build.WHOLE : Build.MODULES);
    showPlan();
    if (config.network().start() != null) {
      say("The first network of those settings is not taken over. Choose its file if you want to begin with it.");
    }
    run.field("seed").set(Long.toString(config.seed()));
    evolution.type(config.evolution());
  }

  /** Starts the simulator for a moment, because only it knows the sensors and motors. */
  private void openPlan() {
    say("");
    Form form = settings.get(task.get());
    Values values;
    try {
      values = form.values();
    } catch (IllegalArgumentException e) {
      say(Words.problem(e));
      return;
    }
    openPlan.setDisable(true);
    openPlan.setText("Looking at the robot");
    Runnable ready =
        () -> {
          openPlan.setDisable(false);
          openPlan.setText("Open the plan");
        };
    session.robot(
        task.get(), values,
        robot -> {
          ready.run();
          List<String> sensors = ModulePlan.names(robot.sensors());
          List<String> motors = ModulePlan.names(robot.motors());
          if (plan == null) {
            try {
              plan = proposed(sensors, motors);
            } catch (IllegalArgumentException e) {
              failed(Words.problem(e));
              return;
            }
          } else {
            plan.adapt(sensors, motors);
          }
          modules.show(plan, robot, Words.label(task.get().name()));
          session.planning.set(true);
        },
        why -> {
          ready.run();
          failed(why);
        });
  }

  private void showPlan() {
    if (plan == null) {
      planFacts.setText("No plan yet");
      Ui.show(picture, false);
      return;
    }
    Ui.show(picture, true);
    picture.show(plan, null);
    int values = plan.places().isEmpty() ? 0 : plan.plan().values();
    planFacts.setText(
        Words.count(plan.places().size(), "module") + ", " + Words.count(plan.designs().size(), "design") + ", "
            + Words.count(values, "value") + " to find");
  }

  private static VBox chosen(String name, String help, HBox choice) {
    return new VBox(4, Ui.label(name, "dial-name"), choice, Ui.label(help, "help"));
  }

  private void suggestFolder() {
    folder.setText(RunItem.next(session.folder).toString());
    folder.end(); // The name matters more than the beginning of a long path.
  }

  private void choose() {
    var chooser = new DirectoryChooser();
    File parent = Path.of(folder.getText().strip()).toAbsolutePath().getParent().toFile();
    chooser.setInitialDirectory(parent.isDirectory() ? parent : null);
    File chosen = chooser.showDialog(getScene().getWindow());
    if (chosen != null) {
      // A folder with something in it is the place for the run, not the run.
      String[] inside = chosen.list();
      boolean empty = inside == null || inside.length == 0;
      folder.setText((empty ? chosen.toPath() : RunItem.next(chosen.toPath())).toString());
    }
  }

  private void showTask() {
    Form form = settings.get(task.get());
    taskColumn.getChildren().setAll(
        Ui.label("Task", "heading"), Ui.label(task.get().description() + ".", "soft"), new FormView(form.fields()));
    start.disableProperty().unbind();
    start.disableProperty().bind(
        Bindings.greaterThan(form.problems().add(evolution.problems()).add(run.problems()), 0)
            .or(session.starting));
  }

  private void say(String text) {
    problem.setText(text);
    Ui.show(problem, !text.isEmpty());
  }

  private void start() {
    if (file != null) {
      take(file);
      if (!problem.getText().isEmpty()) {
        return;
      }
    }
    say("");
    if (build.get() == Build.MODULES && plan == null) {
      planAndStart();
      return;
    }
    Form form = settings.get(task.get());
    try {
      Values values = run.values();
      if (folder.getText().isBlank()) {
        throw new IllegalArgumentException("The run needs a folder");
      }
      session.threads = values.whole("threads");
      var config =
          new RunConfig(
              Long.parseLong(values.text("seed")), task.get(), form.values(), plan(values.text("firstNetwork")),
              evolution.values());
      session.create(
          Path.of(folder.getText().strip()).toAbsolutePath(), config, values.whole("generations"), this::failed);
    } catch (IOException | RuntimeException e) {
      failed(Words.problem(e));
    }
  }

  /** The robot has to say what sensors and motors it has. */
  private void planAndStart() {
    Task chosen = task.get();
    Values values;
    try {
      values = settings.get(chosen).values();
    } catch (IllegalArgumentException e) {
      failed(Words.problem(e));
      return;
    }
    session.robot(
        chosen, values,
        robot -> {
          if (chosen != task.get()) {
            return;
          }
          try {
            plan = proposed(ModulePlan.names(robot.sensors()), ModulePlan.names(robot.motors()));
          } catch (IllegalArgumentException e) {
            failed(Words.problem(e));
            return;
          }
          showPlan();
          start();
        },
        this::failed);
  }

  private NetworkPlan plan(String file) throws IOException {
    if (build.get() == Build.MODULES) {
      if (plan == null) {
        throw new IllegalArgumentException("The modules need a plan. Open it once");
      }
      ModulePlan now = plan.plan();
      List<String> problems = now.problems();
      if (!problems.isEmpty()) {
        throw new IllegalArgumentException(problems.getFirst());
      }
      return new NetworkPlan(transfer.get(), SynapseMode.CONVENTIONAL, null, null).withModules(now);
    }
    if (!file.isBlank()) {
      Genome first = NetworkFiles.read(Path.of(file));
      return NetworkPlan.from(first);
    }
    return new NetworkPlan(
        transfer.get(), synapses.get(), rule.get().equals(NO_RULE) ? null : rule.get(), null)
        .withMirror(mirror);
  }

  private void failed(String why) {
    if (settings.get(task.get()).blame(why)) {
      say("A setting of the task is wrong. It is marked.");
    } else {
      say(why);
    }
  }
}
