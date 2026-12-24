package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.donnington.Spec;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javafx.animation.AnimationTimer;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Node;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.stage.FileChooser;

/** One network in its task, live. Bias, decay and weights can be changed while it runs. */
final class RunView extends BorderPane {
  private final Session session;
  private final Player player;
  private final Theme theme;
  private final SceneView scene;
  private final TracesView traces;
  private final NetworkView network;
  private final Label title = Ui.label("", "title");
  private final Label origin = Ui.label("", "soft");
  private final Label problem = Ui.label("", "problem");
  private final Label hint =
      Ui.label("Select an individual in Evolve, or open a network file.", "soft");
  private final TextField seed = Ui.field(150);
  private final Slider push = new Slider(-1, 1, 0);
  private final HBox pushing = Ui.row(8, Ui.label("Push", "soft"), push);
  private final Button play = Ui.button("Play", "main", this::toggle);
  private final Button step = Ui.button("One step", "plain", this::step);
  private final Button again = Ui.button("Start again", "plain", this::again);
  private final Button other = Ui.button("New start", "plain", this::newStart);
  private final VBox details = Ui.column(14, "inspector");
  private final Label changed = Ui.label("", "soft");
  private final Button undo = Ui.button("Undo", "plain", this::undo);
  private final Button undoAll = Ui.button("Undo all", "plain", this::undoAll);
  private final Button save = Ui.button("Save", "plain", () -> save("Network", "json"));
  private final Button export = Ui.button("Export", "plain", () -> save("Graph or C code", "gml", "c"));
  private final Button analyse;
  /** Whether the network has been loaded while another part of the window was open. */
  private boolean fresh;
  private final ObjectProperty<Double> speed = new SimpleObjectProperty<>(1.0);
  private final ObjectProperty<TracesView.Kind> kind = new SimpleObjectProperty<>(TracesView.Kind.BODY);
  private final BooleanProperty taskOpen = new SimpleBooleanProperty(false);

  private Frame shown;
  private Spec named;
  private String[] names = {};
  private NetworkView.Part chosen;
  private Form taskForm;

  private final AnimationTimer timer =
      new AnimationTimer() {
        @Override
        public void handle(long now) {
          update();
        }
      };

  RunView(Session session, Theme theme) {
    this.session = session;
    this.theme = theme;
    player = session.player;
    analyse = Ui.button("Analyse", "plain", () -> session.mode.set(Session.Mode.ANALYSE));
    scene = new SceneView(theme);
    traces = new TracesView(theme, player.traces());
    network = new NetworkView(theme, 440, 400, false, this::choose);

    speed.addListener((o, a, b) -> player.speed(b));
    kind.addListener((o, a, b) -> show());
    push.setPrefWidth(130);
    push.setMinWidth(80);
    push.valueProperty().addListener((o, a, b) -> push(b.doubleValue()));
    push.setOnMouseReleased(e -> push.setValue(0));
    push.setOnKeyReleased(e -> push.setValue(0));
    seed.setOnAction(e -> typedSeed());

    var head =
        Ui.pair(
            new VBox(title, origin),
            Ui.row(
                10, Ui.button("Open network", "plain", () -> open(this, session)), analyse,
                Ui.choice(speed, RunView::speedName, List.of(0.25, 1.0, 4.0))));
    var seedName = Ui.label("Seed", "soft");
    seedName.setMinWidth(USE_PREF_SIZE);
    var start = Ui.row(8, seedName, seed);
    var controls = Ui.pair(Ui.row(18, pushing, start), Ui.row(8, other, again, step, play));
    ScrollPane curves = Ui.scroll(traces);
    curves.setFitToHeight(true);
    curves.getStyleClass().add("ground");
    var stage =
        Ui.column(
            12, "stage", head, problem, hint, scene, controls,
            Ui.row(0, Ui.choice(kind, k -> k.label, List.of(TracesView.Kind.values()))), curves);
    scene.setMinHeight(190);
    scene.setPrefHeight(330);
    curves.setMinHeight(110);
    VBox.setVgrow(curves, Priority.ALWAYS);
    VBox.setVgrow(scene, Priority.SOMETIMES);
    setCenter(stage);

    ScrollPane inspector = Ui.scroll(details);
    var foot =
        Ui.column(8, "foot", changed, Ui.row(8, undo, undoAll, Ui.space(), save, export));
    var right = new VBox(network, inspector, foot);
    VBox.setVgrow(inspector, Priority.ALWAYS);
    right.getStyleClass().add("side");
    network.setMinHeight(200);
    network.prefHeightProperty().bind(heightProperty().multiply(0.4));
    right.setMinWidth(320);
    right.prefWidthProperty().bind(widthProperty().multiply(0.34).map(w -> Math.clamp(w.doubleValue(), 340, 440)));
    setRight(right);

    session.subject.addListener((o, a, b) -> load());
    session.mode.addListener((o, a, b) -> timing());
    session.edited.addListener(
        (o, a, b) -> {
          network.show(session.edits().now(), names);
          showSeed(session.subject.get().seed());
          showChanges();
          showDetails();
        });
    load();
  }

  private static String speedName(double factor) {
    return factor == 0.25 ? "\u00bc speed" : factor == 1 ? "Real time" : Words.number(factor, 0) + " times";
  }

  private void timing() {
    if (session.mode.get() == Session.Mode.RUN) {
      timer.start();
      if (fresh) {
        player.play();
        fresh = false;
      }
    } else {
      timer.stop();
      player.pause();
    }
  }

  void toggle() {
    Frame now = player.frame();
    if (session.subject.get() == null || now == null) {
      return;
    }
    if (now.playing()) {
      player.pause();
    } else {
      player.play();
    }
  }

  /** Something that belongs to the network was changed, in the running one and in the drawing. */
  private void edited() {
    Genome now = session.edits().now();
    player.change(now);
    network.show(now, names);
    showChanges();
  }

  void undo() {
    if (session.edits() != null) {
      session.edits().undo();
      edited();
      showDetails();
    }
  }

  private void undoAll() {
    session.edits().undoAll();
    edited();
    showDetails();
  }

  private void push(double strength) {
    if (shown != null && shown.pole() != null) {
      player.push(strength * shown.pole().maxForce());
    }
  }

  private void restart(long newSeed) {
    player.restart(newSeed);
    showSeed(newSeed);
  }

  /** The seeds of the evolution are long numbers without meaning, so new starts count from 1. */
  private void newStart() {
    long now = player.frame().seed();
    restart(now == session.subject.get().seed() && now != 1 ? 1 : now + 1);
  }

  private void again() {
    restart(player.frame().seed());
  }

  private void step() {
    player.step();
  }

  private void typedSeed() {
    try {
      String text = seed.getText().strip();
      restart(text.isEmpty() ? session.subject.get().seed() : Long.parseLong(text));
    } catch (NumberFormatException e) {
      Ui.style(seed, "wrong", true);
      session.say("The seed must be a whole number");
    }
  }

  private void showSeed(long now) {
    Subject subject = session.subject.get();
    Ui.style(seed, "wrong", false);
    seed.setPromptText(subject.start());
    seed.setText(now == subject.seed() ? "" : Long.toString(now));
  }

  /** Another network, or the same one in another task. */
  private void load() {
    Subject subject = session.subject.get();
    boolean there = subject != null;
    for (Node node : List.of(scene, seed, play, step, again, other, undo, undoAll, save, export, push, analyse)) {
      node.setDisable(!there);
    }
    Ui.show(hint, !there);
    title.setText(there ? subject.name() : "No network");
    origin.setText(there ? subject.origin() : "");
    shown = null;
    named = null;
    chosen = null;
    problem("");
    if (there) {
      taskForm = new Form(subject.task().parameters());
      taskForm.fill(subject.settings());
      names = NeuronNames.of(subject.genome(), null);
      network.show(session.edits().now(), names);
      showSeed(subject.seed());
      fresh = session.mode.get() != Session.Mode.RUN;
      if (!fresh) {
        player.play();
      }
    }
    network.choose(null);
    showDetails();
    showChanges();
  }

  /** Brings the newest state of the running network into the window. */
  private void update() {
    Frame now = player.frame();
    if (now == null || now == shown || session.subject.get() == null) {
      return;
    }
    if (shown == null || !shown.problem().equals(now.problem())) {
      problem(now.problem());
      taskForm.blame(now.problem());
    }
    shown = now;
    show();
  }

  private void problem(String text) {
    problem.setText(text);
    Ui.show(problem, !text.isEmpty());
  }

  private void show() {
    if (shown == null) {
      return;
    }
    if (shown.spec() != null && !shown.spec().equals(named)) {
      named = shown.spec();
      names = NeuronNames.of(session.subject.get().genome(), named);
      network.show(session.edits().now(), names);
      if (chosen != null) {
        showDetails();
      }
    }
    scene.show(shown);
    traces.show(shown, names, kind.get());
    network.showActivity(shown.outputs(), shown.weights());
    boolean ready = shown.problem().isEmpty();
    Ui.show(pushing, shown.pole() != null);
    play.setText(shown.playing() ? "Pause" : shown.steps() == 0 || shown.finished() ? "Play" : "Continue");
    play.setDisable(!ready);
    step.setDisable(!ready || shown.finished());
  }

  void choose(NetworkView.Part part) {
    chosen = part;
    network.choose(part);
    showDetails();
  }

  private void showChanges() {
    Edits edits = session.edits();
    int count = edits == null ? 0 : edits.count();
    changed.setText(count == 0 ? "Nothing changed" : count == 1 ? "1 value changed" : count + " values changed");
    undo.setDisable(edits == null || !edits.canUndo());
    undoAll.setDisable(count == 0);
  }

  private void showDetails() {
    details.getChildren().clear();
    if (session.subject.get() == null) {
      return;
    }
    if (chosen == null) {
      details.getChildren().addAll(
          Ui.label("Network", "heading"),
          Ui.label("Click a neuron or a connection to change it while the network runs.", "soft"));
    } else if (chosen.neuron()) {
      showNeuron(chosen.index());
    } else {
      showSynapse(chosen.index());
    }
    details.getChildren().addAll(legend(), new Section("Task", taskOpen, task()));
  }

  private void showNeuron(int i) {
    Edits edits = session.edits();
    NeuronGene now = edits.now().neurons().get(i);
    NeuronGene before = edits.original().neurons().get(i);
    details.getChildren().addAll(
        Ui.label(names[i], "heading"),
        new Dial(
            "Bias", before(before.bias()), now.bias(), range(before.bias(), 10),
            v -> {
              edits.bias(i, v);
              edited();
            },
            this::done),
        new Dial(
            "Decay", "How much of its activation the neuron keeps. " + before(before.kappa()), now.kappa(),
            range(before.kappa(), 1),
            v -> {
              edits.kappa(i, v);
              edited();
            },
            this::done));
    if (edits.now().synapseMode() == SynapseMode.DYNAMIC) {
      details.getChildren().add(
          Ui.label(
              "Starts with transmitter level " + Words.number(now.effectiveTransmitter(), 2) + " and receptor level "
                  + Words.number(now.effectiveReceptor(), 2) + ".", "soft"));
    }
  }

  private void showSynapse(int i) {
    Edits edits = session.edits();
    SynapseGene now = edits.now().synapses().get(i);
    double before = edits.original().synapses().get(i).strength();
    String from = names[now.source()];
    details.getChildren().add(
        Ui.label(from + " to " + (now.source() == now.target() ? "itself" : names[now.target()]), "heading"));
    if (edits.now().synapseMode() == SynapseMode.DYNAMIC) {
      details.getChildren().add(
          Ui.label(
              "A dynamic connection has no weight of its own. It comes from the levels of both neurons and was "
                  + Words.number(edits.now().weight(now), 2) + " at the start.", "soft"));
      return;
    }
    var dial =
        new Dial(
            "Weight", before(before), now.strength(), range(before, 10),
            v -> {
              edits.weight(i, v);
              edited();
            },
            this::done);
    details.getChildren().addAll(
        dial,
        Ui.row(
            8,
            Ui.button(
                "Cut", "plain",
                () -> {
                  edits.done();
                  edits.weight(i, 0);
                  dial.show(0);
                  edited();
                  done();
                })));
  }

  private void done() {
    session.edits().done();
    showChanges();
  }

  private static String before(double value) {
    return "Before: " + Words.number(value, 3);
  }

  private static double range(double value, double least) {
    return Math.max(least, Math.ceil(Math.abs(value) * 1.5));
  }

  private Node legend() {
    var lines =
        new Drawing(theme, 200, 24) {
          @Override
          void draw(GraphicsContext g, double w, double h) {
            line(g, 3, 12, 34, 12, theme.now().positive(), 5);
            text(g, "Positive", 44, 12, TextAlignment.LEFT, theme.now().soft(), 13);
            line(g, 124, 12, 154, 12, theme.now().negative(), 5);
            text(g, "Negative", 164, 12, TextAlignment.LEFT, theme.now().soft(), 13);
          }
        };
    lines.setMinHeight(24);
    return new VBox(
        4, lines, Ui.label("Thicker lines are larger weights. The colour of a neuron is its output.", "help"));
  }

  /** The task can be changed here to try the network under other conditions. */
  private Node task() {
    Subject subject = session.subject.get();
    var choice = new SimpleObjectProperty<Task>(subject.task());
    choice.addListener((o, a, b) -> session.show(subject.in(b, new Form(b.parameters()).values())));
    var use = Ui.button("Use these settings", "plain", () -> {});
    use.setOnAction(e -> session.show(subject.in(subject.task(), taskForm.values())));
    use.disableProperty().bind(taskForm.problems().greaterThan(0).or(taskForm.changes().isEqualTo(0)));
    var all = new ArrayList<>(Tasks.all());
    if (!all.contains(subject.task())) {
      all.add(subject.task());
    }
    return new VBox(
        14, Ui.choice(choice, t -> Words.label(t.name()), all), new FormView(taskForm.fields()), use);
  }

  /** Asks for a network file. */
  static void open(Node in, Session session) {
    var chooser = new FileChooser();
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Networks", "*.json", "*.xml"));
    File file = chooser.showOpenDialog(in.getScene().getWindow());
    if (file != null) {
      session.openNetwork(file.toPath());
    }
  }

  private void save(String what, String... endings) {
    var chooser = new FileChooser();
    for (String ending : endings) {
      chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(what + " (." + ending + ")", "*." + ending));
    }
    String name = session.subject.get().name().toLowerCase(java.util.Locale.ROOT).replace(' ', '-');
    chooser.setInitialFileName(name.replaceAll("\\.(json|xml)$", "") + "." + endings[0]);
    File file = chooser.showSaveDialog(getScene().getWindow());
    if (file != null) {
      session.save(file.toPath());
    }
  }
}
