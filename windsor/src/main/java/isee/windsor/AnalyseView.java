package isee.windsor;

import isee.brightwell.Centrality;
import isee.brightwell.Sweep;
import isee.cholsey.Genome;
import isee.cholsey.NeuronType;
import isee.donnington.Parameter;
import isee.donnington.Values;
import isee.windsor.Plan.Span;
import isee.windsor.Session.Mode;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.IntStream;
import javafx.animation.PauseTransition;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Transform;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import javafx.util.StringConverter;
import javax.imageio.ImageIO;

/** The dynamics of the selected network: all tools of brightwell in one place. */
final class AnalyseView extends BorderPane {
  /** What centrality can show. */
  private enum Measure {
    PATHS("Shortest paths through it", Centrality::betweenness),
    CLOSENESS("Few steps to all others", Centrality::closeness),
    WAYS("Ways in times ways out", Centrality::degree),
    IN("Synapses into it", Centrality::in),
    OUT("Synapses from it", Centrality::out);

    private final String label;
    private final Function<Centrality, double[]> values;

    Measure(String label, Function<Centrality, double[]> values) {
      this.label = label;
      this.values = values;
    }
  }

  /** Below this width the tools are above the picture, not beside it. */
  private static final double WIDE = 900;
  private static final Map<Sweep, String> SWEEPS =
      new EnumMap<>(Map.of(
          Sweep.RESTART, "Same start", Sweep.RANDOM, "Random", Sweep.UPWARDS, "Upwards", Sweep.DOWNWARDS, "Downwards"));
  private static final Map<Sweep, String> SWEEP_HELP =
      new EnumMap<>(Map.of(
          Sweep.RESTART, "Every value begins with the same start.",
          Sweep.RANDOM, "Every value begins with another random start. Shows behaviours that exist side by side.",
          Sweep.UPWARDS, "Each value goes on where the smaller one ended. Compare with downwards: a difference is memory.",
          Sweep.DOWNWARDS, "Each value goes on where the larger one ended. Compare with upwards: a difference is memory."));

  private final Session session;
  private final Analysis analysis;
  private final PlotView plot;
  private final NetworkView network;
  private final Label title = Ui.label("", "title");
  private final Label help = Ui.label("", "soft");
  private final Label problem = Ui.label("", "problem");
  private final Label summary = Ui.label("", "soft");
  private final Label hint = Ui.label("Select an individual in Evolve, or open a network file.", "soft");
  private final ProgressBar progress = new ProgressBar(0);
  private final Button cancel;
  private final Button again;
  private final Button back;
  private final Button csv = Ui.button("Export CSV", "plain", () -> export("Table", "csv"));
  private final Button png = Ui.button("Export PNG", "plain", () -> export("Picture", "png"));
  private final VBox details = Ui.column(16, "inspector");
  private final VBox point = Ui.column(4, "point");
  private final BooleanProperty precisionOpen = new SimpleBooleanProperty(true);
  private final BooleanProperty inputsOpen = new SimpleBooleanProperty(false);
  private final ObjectProperty<Measure> measure = new SimpleObjectProperty<>(Measure.PATHS);
  /** Waits until someone has finished typing. */
  private final PauseTransition typed = new PauseTransition(Duration.millis(500));

  private String[] names = {};
  private Form form;
  private Form inputs;
  /** The settings for which the fields at the side were made. */
  private Plan shown;
  private boolean filling;
  /** The result for which the measure of centrality was chosen. */
  private Outcome ranked;

  AnalyseView(Session session, Theme theme) {
    this.session = session;
    analysis = session.analysis;
    plot = new PlotView(theme, this::zoom, this::pick);
    network = new NetworkView(theme, 700, 520, false, part -> {});
    cancel = Ui.button("Cancel", "plain", analysis::cancel);
    again = Ui.button("Calculate again", "plain", analysis::again);
    back = Ui.button("Zoom out", "plain", analysis::back);
    typed.setOnFinished(e -> apply());

    var head = new VBox(4, Ui.pair(title, Ui.row(8, back, csv, png)), help);
    var picture = new StackPane(plot, network);
    picture.setMinHeight(200);
    VBox.setVgrow(picture, Priority.ALWAYS);
    progress.setPrefWidth(120);
    progress.setMinWidth(60);
    progress.progressProperty().bind(analysis.calculator().progress());
    HBox.setHgrow(summary, Priority.ALWAYS);
    summary.setMaxWidth(Double.MAX_VALUE);
    var foot = Ui.row(10, summary, progress, cancel, again);
    foot.setMinHeight(42); // So that the picture keeps its size when this changes.
    var stage = Ui.column(12, "stage", head, problem, hint, picture, foot);

    var center = new BorderPane(stage);
    Pane column = tools(new VBox(2));
    Pane rows = tools(new FlowPane(2, 2));
    column.setPrefWidth(178);
    column.setMinWidth(178);
    column.setStyle("-fx-padding: 18 0 18 14;");
    rows.setStyle("-fx-padding: 12 12 0 12;");
    Runnable arrange =
        () -> {
          boolean wide = getWidth() == 0 || getWidth() > WIDE;
          center.setLeft(wide ? column : null);
          center.setTop(wide ? null : rows);
        };
    widthProperty().addListener((o, a, b) -> arrange.run());
    arrange.run();
    setCenter(center);
    var side = Ui.scroll(details, 300);
    side.getStyleClass().add("side");
    setRight(side);

    analysis.tool.addListener((o, a, b) -> typed.stop());
    analysis.plan.addListener((o, a, b) -> showPlan());
    analysis.outcome.addListener((o, a, b) -> showOutcome());
    analysis.problem.addListener((o, a, b) -> showState());
    analysis.zoomed.addListener((o, a, b) -> showState());
    analysis.calculator().busy().addListener((o, a, b) -> showState());
    measure.addListener((o, a, b) -> showOutcome());
    session.mode.addListener((o, a, b) -> open());
    session.subject.addListener((o, a, b) -> open());
    showPlan();
    showState();
  }

  private Pane tools(Pane pane) {
    pane.getStyleClass().add("tools");
    for (Tool each : Tool.values()) {
      var button = new ToggleButton(each.label);
      if (pane instanceof VBox) {
        button.setMaxWidth(Double.MAX_VALUE);
      }
      button.setSelected(analysis.tool.get() == each);
      button.setOnAction(
          e -> {
            button.setSelected(true);
            analysis.tool.set(each);
          });
      analysis.tool.addListener((o, a, b) -> button.setSelected(b == each));
      pane.getChildren().add(button);
    }
    return pane;
  }

  /** Takes over the network of Run, with the changes made there. */
  private void open() {
    if (session.mode.get() != Mode.ANALYSE || session.subject.get() == null) {
      return;
    }
    names = NeuronNames.of(session.subject.get().genome(), null);
    shown = null;
    analysis.open(session.edits().now(), session.edits().original());
    showPlan();
    session.names(
        better -> {
          names = better;
          shown = null;
          showPlan();
          showOutcome();
        });
  }

  private void showState() {
    boolean there = session.subject.get() != null;
    boolean busy = analysis.calculator().busy().get();
    Outcome outcome = analysis.outcome.get();
    boolean full = analysis.finished();
    Ui.show(hint, !there);
    problem.setText(analysis.problem.get());
    Ui.show(problem, !problem.getText().isEmpty());
    Ui.show(progress, busy);
    Ui.show(cancel, busy);
    Ui.show(again, there && !busy && !full && analysis.problem.get().isEmpty());
    Ui.show(back, analysis.zoomed.get());
    csv.setDisable(!full);
    png.setDisable(!full);
    if (outcome == null) {
      summary.setText(busy ? "Calculating" : "");
    } else if (busy) {
      summary.setText(outcome.coarse() ? "A first rough picture. The full one follows." : "Calculating");
    } else if (!full) {
      summary.setText("Cancelled. This is not the result for the present settings.");
    } else {
      summary.setText(new Findings(outcome, names).summary());
    }
  }

  private void showOutcome() {
    Outcome now = analysis.outcome.get();
    boolean centrality = analysis.tool.get() == Tool.CENTRALITY;
    Ui.show(plot, !centrality);
    Ui.show(network, centrality);
    if (centrality && now != null) {
      var c = (Centrality) now.data();
      if (now != ranked) {
        ranked = now;
        // Small networks have no paths through a neuron, so this looks for a measure that says something.
        if (allZero(measure.get(), c)) {
          Arrays.stream(Measure.values()).filter(m -> !allZero(m, c)).findFirst().ifPresent(measure::set);
        }
      }
      network.show(now.plan().genome(), names);
      network.showShares(measure.get().values.apply(c));
      showPlan();
    } else if (!centrality) {
      plot.show(now, names);
    }
    showState();
  }

  private static boolean allZero(Measure measure, Centrality c) {
    return Arrays.stream(measure.values.apply(c)).noneMatch(v -> v > 0);
  }

  // Settings

  private void showPlan() {
    Plan now = analysis.plan.get();
    title.setText(analysis.tool.get().label);
    help.setText(analysis.tool.get().help);
    showPoint(null);
    if (now == null) {
      shown = null;
      details.getChildren().setAll(about());
      return;
    }
    boolean same = shown != null && shown.tool() == now.tool() && shown.genome() == now.genome()
        && Objects.equals(shown.x(), now.x()) && Objects.equals(shown.y(), now.y())
        && shown.sweep() == now.sweep() && now.tool() != Tool.CENTRALITY;
    shown = now;
    if (!same) {
      build(now);
    } else if (form.problems().get() > 0 || !form.values().equals(now.values())) {
      filling = true;
      form.fill(now.values());
      filling = false;
    }
  }

  private VBox about() {
    Subject subject = session.subject.get();
    int changed = session.edits() == null ? 0 : session.edits().count();
    var box = new VBox(2);
    if (subject != null) {
      box.getChildren().addAll(
          Ui.label(subject.name(), "heading"),
          Ui.label(changed == 0 ? subject.origin() : "Changed by hand: " + Words.count(changed, "value"), "soft"));
      if (analysis.tool.get().hasInputs()) {
        box.getChildren().add(Ui.label("Alone, without its task. The inputs keep their values.", "help"));
      }
    }
    box.getChildren().add(Ui.button("Open network", "link", () -> RunView.open(this, session)));
    return box;
  }

  private void build(Plan plan) {
    Tool tool = plan.tool();
    details.getChildren().setAll(about(), point);
    if (tool == Tool.CENTRALITY) {
      details.getChildren().addAll(centrality(plan));
      return;
    }
    form = new Form(tool.parameters());
    form.fill(plan.values());
    form.fields().forEach(f -> f.text.addListener((o, a, b) -> type()));
    if (!tool.kindsX().isEmpty()) {
      List<Variable> all = Variable.all(plan.genome(), tool.kindsX());
      details.getChildren().add(
          varied(tool.isMap() && plan.y() != null ? "Horizontal" : "What changes", all, plan.x(), "X", x -> vary(x, null)));
      if (tool.isMap() && plan.y() != null) {
        details.getChildren().add(varied("Vertical", all, plan.y(), "Y", y -> vary(null, y)));
      }
    } else if (tool == Tool.TRANSIENTS && !plan.inputs().isEmpty()) {
      var all = new ArrayList<Variable>();
      all.add(null);
      all.addAll(Variable.all(plan.genome(), List.of(Variable.Kind.INPUT)));
      details.getChildren().add(
          group("Changes for a while", choice(all, plan.x(), v -> v == null ? "Nothing" : nameOf(v), x -> analysis.vary(x, null)),
              new FormView(List.of(form.field("pulse")))));
    }
    if (tool.hasNeuron()) {
      details.getChildren().add(neurons(plan));
    }
    if (tool.sweeps()) {
      var sweep = new SimpleObjectProperty<>(plan.sweep());
      sweep.addListener((o, a, b) -> analysis.change(analysis.plan.get().with(b)));
      details.getChildren().add(
          group("Start for each value", choice(List.of(Sweep.values()), plan.sweep(), SWEEPS::get, sweep::set),
              Ui.label(SWEEP_HELP.get(plan.sweep()), "help")));
    }
    List<Form.Field> rest =
        form.fields().stream()
            .filter(f -> !f.parameter.name().matches("(from|to)[XY]|pulse"))
            .toList();
    details.getChildren().add(new Section("Precision", precisionOpen, new FormView(rest)));
    if (!plan.inputs().isEmpty()) {
      details.getChildren().add(new Section("Inputs", inputsOpen, inputs(plan)));
    }
    details.getChildren().add(Ui.button("Back to the first settings", "link", analysis::reset));
  }

  private static VBox group(String name, Node... nodes) {
    var box = new VBox(6, Ui.label(name, "dial-name"));
    box.getChildren().addAll(nodes);
    return box;
  }

  private String nameOf(Variable variable) {
    return variable.name(analysis.genome(), names);
  }

  private static <T> ComboBox<T> choice(List<T> all, T now, Function<T, String> name, Consumer<T> chosen) {
    var box = new ComboBox<T>();
    box.getItems().setAll(all);
    box.setMaxWidth(Double.MAX_VALUE);
    box.setPrefWidth(264);
    box.setVisibleRowCount(14);
    box.setConverter(
        new StringConverter<>() {
          @Override
          public String toString(T value) {
            return value == null && !all.contains(null) ? "" : name.apply(value);
          }

          @Override
          public T fromString(String text) {
            throw new UnsupportedOperationException();
          }
        });
    box.setValue(now);
    box.valueProperty().addListener((o, a, b) -> chosen.accept(b));
    return box;
  }

  private void vary(Variable x, Variable y) {
    Plan now = analysis.plan.get();
    Variable newX = x == null ? now.x() : x;
    Variable newY = y == null ? now.y() : y;
    if (newX.equals(newY)) {
      // Both axes the same would be a line, so they change places.
      analysis.vary(x == null ? now.y() : newX, x == null ? newY : now.x());
    } else {
      analysis.vary(newX, newY);
    }
  }

  private Node varied(String title, List<Variable> all, Variable now, String axis, Consumer<Variable> chosen) {
    var wrong = Ui.label("", "problem-text");
    Form.Field from = form.field("from" + axis);
    Form.Field to = form.field("to" + axis);
    Runnable show =
        () -> {
          wrong.setText(from.problem.get().isEmpty() ? to.problem.get() : from.problem.get());
          Ui.show(wrong, !wrong.getText().isEmpty());
        };
    from.problem.addListener((o, a, b) -> show.run());
    to.problem.addListener((o, a, b) -> show.run());
    show.run();
    return group(
        title, choice(all, now, this::nameOf, chosen),
        Ui.row(8, Ui.label("from", "soft"), number(from), Ui.label("to", "soft"), number(to)), wrong);
  }

  private static TextField number(Form.Field field) {
    TextField input = Ui.field(90);
    input.getStyleClass().add("number");
    input.textProperty().bindBidirectional(field.text);
    field.problem.addListener((o, a, b) -> Ui.style(input, "wrong", !b.isEmpty()));
    return input;
  }

  private Node neurons(Plan plan) {
    List<Integer> all = IntStream.of(Plan.active(plan.genome())).boxed().toList();
    if (plan.tool() == Tool.BIFURCATION) {
      return group(
          "Output shown", choice(all, plan.neuron(), i -> names[i], i -> analysis.change(analysis.plan.get().withNeurons(i, i))));
    }
    return group(
        "Outputs shown",
        choice(all, plan.neuron(), i -> names[i], i -> analysis.change(analysis.plan.get().withNeurons(i, analysis.plan.get().other()))),
        Ui.label("against", "soft"),
        choice(all, plan.other(), i -> names[i], i -> analysis.change(analysis.plan.get().withNeurons(analysis.plan.get().neuron(), i))));
  }

  private Node inputs(Plan plan) {
    int[] all = plan.genome().indices(NeuronType.INPUT);
    var parameters = new ArrayList<Parameter>();
    for (int i = 0; i < all.length; i++) {
      parameters.add(Parameter.number(names[all[i]], "", -1e6, 1e6, 0));
    }
    inputs = new Form(parameters);
    var values = new Values(parameters, Map.of());
    for (int i = 0; i < all.length; i++) {
      values = values.with(names[all[i]], plan.inputs().get(i).toString());
    }
    inputs.fill(values);
    inputs.fields().forEach(f -> f.text.addListener((o, a, b) -> type()));
    return new VBox(
        10, Ui.label("Sensors go from \u22121 to 1. One that is varied above ignores its value here.", "help"),
        new FormView(inputs.fields()));
  }

  private void type() {
    if (!filling) {
      typed.playFromStart();
    }
  }

  /** What was typed becomes the new calculation, if nothing is wrong. */
  private void apply() {
    Plan now = analysis.plan.get();
    if (now == null || form == null || now.tool() == Tool.CENTRALITY) {
      return;
    }
    form.check();
    if (form.problems().get() > 0 || inputs != null && !now.inputs().isEmpty() && inputs.problems().get() > 0) {
      return;
    }
    Values values = form.values();
    for (String axis : List.of("X", "Y")) {
      if (values.asMap().containsKey("from" + axis) && values.number("from" + axis) >= values.number("to" + axis)) {
        form.mark("to" + axis, "The end must be larger than the beginning");
        return;
      }
    }
    Plan next = now.with(values);
    if (!now.inputs().isEmpty()) {
      Values given = inputs.values();
      next = next.withInputs(inputs.fields().stream().map(f -> given.number(f.parameter.name())).toList());
    }
    analysis.change(next);
  }

  // The picture

  private void zoom(Span x, Span y) {
    typed.stop();
    analysis.zoom(x, y);
  }

  private void pick(double x, double y) {
    Outcome outcome = analysis.outcome.get();
    if (outcome == null) {
      return;
    }
    showPoint(new Findings(outcome, names).at(x, y));
    plot.choose(new Point2D(x, y));
  }

  /** Shows the values of a point that was clicked. */
  private void showPoint(Findings.Point chosen) {
    point.getChildren().clear();
    Ui.show(point, chosen != null);
    if (chosen == null) {
      plot.choose(null);
      return;
    }
    point.getChildren().add(Ui.label("Selected point", "dial-name"));
    chosen.lines().forEach(line -> point.getChildren().add(Ui.label(line, "soft")));
    if (chosen.values().isEmpty()) {
      return;
    }
    Genome changed = chosen.in(analysis.genome());
    if (changed == null) {
      point.getChildren().add(
          Ui.label("Inputs and starts are not part of the network. In Run they come from the task.", "help"));
    } else {
      point.getChildren().add(Ui.button("Run it like this", "main", () -> session.runLike(changed)));
    }
  }

  private List<Node> centrality(Plan plan) {
    Outcome now = analysis.outcome.get();
    var list = new VBox(8);
    if (now != null && now.data() instanceof Centrality c) {
      double[] shares = measure.get().values.apply(c);
      IntStream.range(0, shares.length).boxed()
          .sorted(Comparator.comparingDouble(i -> -shares[i]))
          .limit(200)
          .forEach(
              i -> {
                var bar = new ProgressBar(shares[i]);
                bar.setPrefWidth(90);
                list.getChildren().add(
                    Ui.row(8, Ui.label(names[i], "dial-name"), Ui.space(), bar, share(shares[i])));
              });
    }
    return List.of(
        group("Measure", choice(List.of(Measure.values()), measure.get(), m -> m.label, measure::set)),
        Ui.label("Larger and darker neurons have more. 100% is the highest in this network.", "help"), list);
  }

  private static Label share(double value) {
    var label = Ui.label(Math.round(100 * value) + "%", "soft");
    label.setMinWidth(40);
    label.setStyle("-fx-alignment: center-right;");
    return label;
  }

  // Files

  private void export(String what, String ending) {
    var chooser = new FileChooser();
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(what + " (." + ending + ")", "*." + ending));
    String name = session.subject.get().name().replaceAll("\\.(json|xml)$", "") + " " + analysis.tool.get().label;
    chooser.setInitialFileName(name.toLowerCase(Locale.ROOT).replace(' ', '-') + "." + ending);
    File file = chooser.showSaveDialog(getScene().getWindow());
    if (file != null) {
      export(file);
    }
  }

  /** As a picture if the name ends with .png, otherwise as a table. */
  void export(File file) {
    if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".png")) {
      Outcome outcome = analysis.outcome.get();
      session.save(file.toPath(), outcome::writeCsv);
      return;
    }
    BufferedImage picture = picture();
    session.save(
        file.toPath(),
        to -> {
          if (!ImageIO.write(picture, "png", to.toFile())) {
            throw new IOException("No picture could be written to " + to);
          }
        });
  }

  /** Twice as fine as on the screen, for printing. */
  private BufferedImage picture() {
    var settings = new SnapshotParameters();
    settings.setTransform(Transform.scale(2, 2));
    settings.setFill(plot.theme.now().ground());
    var image = (analysis.tool.get() == Tool.CENTRALITY ? network : plot).snapshot(settings, null);
    return Pictures.copy(image);
  }

  PlotView plot() {
    return plot;
  }
}
