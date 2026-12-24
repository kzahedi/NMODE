package nmode.windsor;

import nmode.donnington.Parameter;
import nmode.donnington.Task;
import nmode.donnington.Values;
import nmode.donnington.Trait;
import nmode.wallingford.Evolution;
import nmode.wallingford.EvolutionSettings;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder.Entry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import java.util.function.Function;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** Evolution: every individual over time, the latest generation, the parameters. Or the form for a new experiment. */
final class EvolveView extends BorderPane {
  private static final int MORE = 200;
  /** Nobody scrolls further than this. */
  private static final int ROWS = 1000;

  private record Row(int rank, Entry entry) {}

  /** What the picture shows. */
  private enum View {
    FITNESS(History.Measure.FITNESS),
    NEURONS(History.Measure.NEURONS),
    SYNAPSES(History.Measure.SYNAPSES),
    BEHAVIOUR("Behaviour", "What the latest generation does. A ring marks the best of each class."),
    FAMILY("Family tree", "Everyone who has children in the next generation, with all ancestors. Click one to select it.");

    /** Null if it is no curve. */
    final History.Measure measure;
    final String label;
    final String hint;

    View(History.Measure measure) {
      this.measure = measure;
      label = measure.label;
      hint = "Each dot is one individual. Click one to follow its ancestors.";
    }

    View(String label, String hint) {
      measure = null;
      this.label = label;
      this.hint = hint;
    }
  }

  private final Session session;
  private final LineagePlot plot;
  private final BehaviourPlot behaviour;
  private final FamilyPlot family;
  /** Which measures are the axes, if there are more than two. */
  private final ComboBox<String> across = new ComboBox<>();
  private final ComboBox<String> up = new ComboBox<>();
  private final HBox axes = Ui.row(8, Ui.label("Across", "soft"), across, Ui.label("Up", "soft"), up);
  private final ObjectProperty<View> view = new SimpleObjectProperty<>(View.FITNESS);
  private final Label hint = Ui.label("", "soft");
  private final TableView<Row> table = new TableView<>();
  private final Label title = Ui.label("", "title");
  private final Label facts = Ui.label("", "soft");
  private final Label problem = Ui.label("", "problem");
  private final Button main = Ui.button("Continue", "main", this::toggle);
  private final Button one = Ui.button("One generation", "plain", this::one);
  private final Button stop = Ui.button("Stop", "plain", this::stop);
  private final Form until =
      new Form(List.of(Parameter.whole("until", "Pauses at this generation", 1, Integer.MAX_VALUE, MORE)));
  private final Form form = new Form(allParameters());
  /** The settings of the task that can change during the run. Every task has others. */
  private Form taskForm = new Form(List.of());
  private Task task;
  private final VBox taskSection = new VBox();
  private final Label changes = Ui.label("", "soft");
  private final Button apply = Ui.button("Apply", "main", this::apply);
  private final Button discard = Ui.button("Discard", "plain", this::discard);
  private RunController shown;
  private List<Entry> inTable = List.of();
  private boolean updating;

  EvolveView(Session session, Theme theme) {
    this.session = session;
    plot = new LineagePlot(theme, session::pick);
    behaviour = new BehaviourPlot(theme, session::pick);
    family = new FamilyPlot(theme, session::pick);
    buildTable();
    var controls = Ui.row(10, untilField(), one, stop, main);
    controls.setMaxHeight(USE_PREF_SIZE);
    var head = Ui.pair(new VBox(title, facts, Ui.button("New run like this", "link", this::again)), controls);
    HBox views = Ui.choice(view, v -> v.label, List.of(View.values()));
    var plotHead =
        Ui.pair(hint, views);
    for (ComboBox<String> box : List.of(across, up)) {
      box.setOnAction(e -> plot());
    }
    var pictures = new StackPane(plot, behaviour, family);
    Runnable look =
        () -> {
          boolean lineage = view.get().measure != null;
          plot.setVisible(lineage);
          behaviour.setVisible(view.get() == View.BEHAVIOUR);
          family.setVisible(view.get() == View.FAMILY);
          hint.setText(view.get().hint);
          if (lineage) {
            plot.measure.set(view.get().measure);
          }
          plot();
        };
    view.addListener((o, a, b) -> look.run());
    look.run();
    var center = Ui.column(12, "stage", head, problem, plotHead, axes, pictures, table);
    VBox.setVgrow(pictures, Priority.ALWAYS);
    table.setPrefHeight(270);
    table.setMinHeight(120);
    pictures.setMinHeight(180);
    session.showSettings = this::showSettings;
    session.showPicture = name -> view.set(View.valueOf(name.toUpperCase(Locale.ROOT)));

    var setupForm = new Form(allParameters());
    var modules = new ModulesView(session, theme, () -> session.planning.set(false));
    var setup = new SetupView(session, theme, setupForm, modules);
    var different = Ui.label("", "soft");
    Runnable count =
        () -> {
          int n = setupForm.changes().get();
          different.setText(n == 0 ? "All at their standard" : n == 1 ? "1 differs from the standard" : n + " differ from the standard");
        };
    setupForm.changes().addListener((o, a, b) -> count.run());
    count.run();
    var setupPanel = new SettingsPanel(setupForm, Ui.column(8, "foot", different));
    var runPanel = new SettingsPanel(form, taskSection, Ui.column(8, "foot", changes, Ui.row(8, apply, discard)));

    setCenter(new StackPane(center, setup, modules));
    var panels = new StackPane(runPanel, setupPanel);
    setRight(panels);
    Runnable choose =
        () -> {
          boolean isNew = session.setup.get();
          setup.setVisible(isNew);
          setupPanel.setVisible(isNew);
          center.setVisible(!isNew);
          runPanel.setVisible(!isNew);
          boolean planning = isNew && session.planning.get();
          modules.setVisible(planning);
          setup.setVisible(isNew && !planning);
          setRight(planning ? null : panels); // The plan needs all the room.
        };
    session.setup.addListener((o, a, b) -> choose.run());
    session.planning.addListener((o, a, b) -> choose.run());
    choose.run();

    session.news.addListener((o, a, b) -> update());
    // The rest of the page changes only after a generation.
    var clock = new Timeline(new KeyFrame(Duration.millis(250), e -> showFacts()));
    clock.setCycleCount(Animation.INDEFINITE);
    clock.play();
    session.item.addListener((o, a, b) -> update());
    session.pick.addListener(
        (o, a, b) -> {
          plot();
          selectRow();
        });
    form.changes().addListener((o, a, b) -> showChanges());
    form.problems().addListener((o, a, b) -> showChanges());
    until.problems().addListener((o, a, b) -> update());
    update();
  }

  private void again() {
    if (shown != null) {
      RunConfig config = shown.config();
      // As they are now, also if they were changed during the run.
      session.like(
          new RunConfig(config.seed(), config.task(), shown.taskSettings(), config.network(), shown.settings()));
    }
  }

  private static List<Parameter> allParameters() {
    return EvolutionSettings.byGroup().values().stream().flatMap(List::stream).toList();
  }

  private HBox untilField() {
    TextField field = Ui.field(72);
    field.getStyleClass().add("number");
    field.textProperty().bindBidirectional(until.field("until").text);
    until.problems().addListener((o, a, b) -> Ui.style(field, "wrong", b.intValue() > 0));
    // Also while it runs.
    field.setOnAction(
        e -> {
          if (until.problems().get() == 0 && shown != null && shown.state() == RunController.State.RUNNING) {
            shown.start(until.values().whole("until"), session.threads);
          }
        });
    var name = Ui.label("Pause at", "soft");
    name.setMinWidth(USE_PREF_SIZE);
    return Ui.row(8, name, field);
  }

  /** Starts, goes on or pauses. */
  void toggle() {
    if (session.setup.get() || shown == null || main.isDisabled()) {
      return;
    }
    if (shown.state() == RunController.State.RUNNING) {
      shown.pause();
      return;
    }
    int now = shown.history().generations();
    if (until.values().whole("until") <= now) {
      until.field("until").set(Integer.toString(now + MORE));
    }
    shown.start(until.values().whole("until"), session.threads);
  }

  private void one() {
    shown.start(shown.history().generations() + 1, session.threads);
  }

  private void stop() {
    shown.stop();
  }

  private void update() {
    RunItem item = session.item.get();
    RunController run = session.run();
    if (run != shown) {
      shown = run;
      if (run != null) {
        int next = run.history().generations() + MORE;
        until.field("until").set(Integer.toString(run.until() > 0 ? run.until() : next));
        form.fill(run.settings());
        showTask(run);
      }
    }
    title.setText(item == null ? "" : item.name);
    for (var node : List.of(main, one, stop)) {
      node.setDisable(run == null);
    }
    if (run == null) {
      facts.setText(item == null || !item.problem.isEmpty() ? "" : "Reading " + item.path);
      showProblem(item == null ? "" : item.problem);
      table.getItems().clear();
      inTable = List.of();
      plot.show(new History(), null);
      return;
    }
    RunController.State state = run.state();
    showFacts();
    showProblem(
        run.problem().isEmpty()
            ? ""
            : "Stopped by a problem: " + run.problem() + ". Everything up to generation " + run.history().generations()
                + " is in the folder, and Continue goes on from there.");
    main.setText(
        switch (state) {
          case RUNNING, PAUSING -> "Pause";
          case STOPPED, PAUSED, STOPPING, FAILED -> run.history().generations() == 0 ? "Start" : "Continue";
        });
    boolean waiting = state == RunController.State.PAUSING || state == RunController.State.STOPPING;
    main.setDisable(waiting || run.elsewhere() || until.problems().get() > 0);
    one.setDisable(state.busy() || run.elsewhere());
    stop.setDisable(
        state == RunController.State.STOPPED || state == RunController.State.FAILED
            || state == RunController.State.STOPPING);
    if (run.latest() != inTable) {
      inTable = run.latest();
      fillTable();
    }
    plot();
    showChanges();
  }

  private void showFacts() {
    RunItem item = session.item.get();
    if (item != null && item.run != null && item.run == shown) {
      facts.setText(facts(item, shown, shown.state()));
    }
  }

  /** Like "generation 12 done, now 57/110". */
  private static String progress(RunController run) {
    Evolution.Progress now = run.progress();
    if (now == null) {
      return "";
    }
    String count = now.done() + "/" + now.total();
    return ". Generation " + (run.history().generations() + 1) + ": "
        + (now.again() ? "everyone tested, the better half again " + count : count + " tested");
  }

  private static String facts(RunItem item, RunController run, RunController.State state) {
    var text = new StringBuilder(item.group);
    List<Entry> latest = run.latest();
    if (latest.isEmpty()) {
      text.append(state.busy() ? ", first generation" : ", not started");
    } else {
      text.append(", generation ").append(run.history().generations());
      text.append(", ").append(Words.count(latest.size(), "individual"));
      text.append(", best ").append(Words.number(History.fittest(latest).fitness(), 1));
    }
    text.append(progress(run));
    return switch (state) {
      case PAUSING -> text + ". Pauses after this generation";
      case STOPPING -> text + ". Stopping";
      case STOPPED, RUNNING, PAUSED, FAILED ->
          run.elsewhere() ? text + ". Another program evolves it, shown live" : text.toString();
    };
  }

  private void showProblem(String text) {
    problem.setText(text);
    Ui.show(problem, !text.isEmpty());
  }

  private void plot() {
    if (shown != null) {
      Session.Pick pick = session.pick.get();
      Entry chosen = pick != null && pick.item() == session.item.get() ? pick.entry() : null;
      plot.show(shown.history(), chosen);
      if (view.get() == View.FAMILY) {
        family.show(shown.history(), shown.latest(), chosen);
      }
      List<Trait> traits = shown.traits();
      List<String> names = traits.stream().map(Trait::name).toList();
      if (!names.equals(across.getItems())) {
        across.getItems().setAll(names);
        up.getItems().setAll(names);
        across.getSelectionModel().select(0);
        up.getSelectionModel().select(Math.min(1, names.size() - 1));
      }
      Ui.show(axes, view.get() == View.BEHAVIOUR && names.size() > 2);
      behaviour.show(
          shown.latest(), traits, Math.max(0, across.getSelectionModel().getSelectedIndex()),
          names.size() < 2 ? 1 : up.getSelectionModel().getSelectedIndex(), shown.settings().whole("ways"), chosen);
    }
  }

  private void fillTable() {
    var rows = new ArrayList<Row>();
    for (int i = 0; i < Math.min(ROWS, inTable.size()); i++) {
      rows.add(new Row(i + 1, inTable.get(i)));
    }
    updating = true;
    table.getItems().setAll(rows);
    updating = false;
    selectRow();
  }

  private void selectRow() {
    Session.Pick pick = session.pick.get();
    updating = true;
    table.getSelectionModel().clearSelection();
    if (pick != null && pick.item() == session.item.get()) {
      for (Row row : table.getItems()) {
        if (row.entry().id() == pick.entry().id()) {
          table.getSelectionModel().select(row);
          break;
        }
      }
    }
    updating = false;
  }

  private void buildTable() {
    table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    table.setPlaceholder(Ui.label("Nobody yet", "soft"));
    column("Rank", r -> Integer.toString(r.rank()));
    column("Individual", r -> Long.toString(r.entry().id()));
    column("Fitness", r -> Words.number(r.entry().fitness(), 2));
    column("After costs", r -> Words.number(r.entry().afterCosts(), 2));
    column("Age", r -> Integer.toString(r.entry().generation() - r.entry().born()));
    column("Hidden", r -> Integer.toString(r.entry().hidden()));
    column("Synapses", r -> Integer.toString(r.entry().synapses()));
    column("Offspring", r -> Integer.toString(r.entry().offspring()));
    column("Parent", r -> r.entry().parent() < 0 ? "none" : Long.toString(r.entry().parent()));
    // Narrow columns would cut their titles.
    table.widthProperty().addListener(
        (o, a, b) ->
            table.getColumns().stream()
                .filter(c -> List.of("Age", "Offspring", "Parent").contains(c.getText()))
                .forEach(c -> c.setVisible(b.doubleValue() > 780)));
    table.getSelectionModel().selectedItemProperty().addListener(
        (o, a, b) -> {
          if (!updating && b != null) {
            session.pick(b.entry());
          }
        });
  }

  private void column(String name, Function<Row, String> value) {
    var column = new TableColumn<Row, String>(name);
    column.setCellValueFactory(c -> new SimpleStringProperty(value.apply(c.getValue())));
    column.setSortable(false);
    column.setReorderable(false);
    column.setMinWidth(Drawing.width(name, 14) + 32);
    table.getColumns().add(column);
  }

  private void showChanges() {
    int wrong = form.problems().get() + taskForm.problems().get();
    int count = form.changes().get() + taskForm.changes().get();
    apply.setDisable(count == 0 || wrong > 0);
    discard.setDisable(count == 0);
    if (wrong > 0) {
      changes.setText(wrong == 1 ? "1 value is wrong" : wrong + " values are wrong");
    } else if (count > 0) {
      changes.setText(Words.count(count, "change") + ", not applied yet");
    } else {
      changes.setText("No changes");
    }
  }

  private void apply() {
    if (shown == null) {
      return;
    }
    Values values = form.values();
    shown.change(values);
    form.fill(values);
    if (taskForm.changes().get() > 0) {
      Values ofTask = with(shown.taskSettings(), taskForm);
      shown.changeTask(ofTask);
      fill(taskForm, ofTask);
    }
    showChanges();
    session.say("The new parameters count from the next generation on");
  }

  /** What was typed but not applied stays. */
  private void showSettings() {
    if (shown != null) {
      form.refill(shown.settings());
      taskForm.refill(some(taskForm, shown.taskSettings()));
      showChanges();
    }
  }

  private void showTask(RunController run) {
    // Not by the name: an experiment can have changed since an older run.
    if (task != run.config().task()) {
      task = run.config().task();
      taskForm = new Form(run.config().task().changeable());
      taskForm.changes().addListener((o, a, b) -> showChanges());
      taskForm.problems().addListener((o, a, b) -> showChanges());
      taskSection.getChildren().setAll(
          new Section("Task", new SimpleBooleanProperty(true), new FormView(taskForm.fields())));
    }
    fill(taskForm, run.taskSettings());
  }

  private static void fill(Form form, Values all) {
    form.fill(some(form, all));
  }

  /** Only those that are in the form. */
  private static Values some(Form form, Values all) {
    var values = new HashMap<String, String>();
    form.fields().forEach(f -> values.put(f.parameter.name(), all.text(f.parameter.name())));
    return new Values(form.fields().stream().map(f -> f.parameter).toList(), values);
  }

  private static Values with(Values all, Form form) {
    Values now = all;
    for (Map.Entry<String, String> each : form.values().asMap().entrySet()) {
      now = now.with(each.getKey(), each.getValue());
    }
    return now;
  }

  private void discard() {
    if (shown != null) {
      form.fill(shown.settings());
      fill(taskForm, shown.taskSettings());
      showChanges();
    }
  }
}
