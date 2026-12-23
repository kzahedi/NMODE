package nmode.windsor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import nmode.cholsey.Genome;
import nmode.donnington.Spec;
import nmode.wallingford.ModuleFiles;
import nmode.wallingford.ModulePlan;
import nmode.wallingford.PlanEditor;
import nmode.wallingford.PlanEditor.Design;
import nmode.wallingford.PlanEditor.Link;
import nmode.wallingford.PlanEditor.Place;
import nmode.wallingford.PlanEditor.Proposal;

/** The page on which a person divides the controller of a robot into modules. */
final class ModulesView extends BorderPane {
  private static final int SHOWN = 16;

  private final Session session;
  private final Theme theme;
  private final PlanMap map;
  private final VBox designs = new VBox(2);
  private final VBox free = new VBox(6);
  private final VBox freedom = new VBox(6);
  private final VBox inspector = Ui.column(10, "inspector");
  private final VBox size = new VBox(6);
  private final Label problem = Ui.label("", "problem");
  private final Label title = Ui.label("", "title");
  private PlanEditor plan;
  private Spec robot;
  private Object chosen;

  /** @param done goes back to the other settings */
  ModulesView(Session session, Theme theme, Runnable done) {
    this.session = session;
    this.theme = theme;
    designs.getStyleClass().add("designs");
    map = new PlanMap(theme, 760, 480, false, this::choose, this::changed);
    VBox.setVgrow(map, Priority.ALWAYS);

    var add =
        new VBox(
            6, wide(Ui.button("Module", "plain", () -> choose(plan.add(false)))),
            wide(Ui.button("Coupling", "plain", () -> choose(plan.add(true)))));
    var files =
        new VBox(
            6, wide(Ui.button("Open a plan", "plain", this::open)), wide(Ui.button("Take from a run", "plain", this::fromRun)),
            wide(Ui.button("Save this plan", "plain", this::save)));
    var left =
        Ui.column(
            10, "inspector", Ui.label("Designs", "heading"), designs,
            Ui.label("A design evolves once and can have several places.", "help"), Ui.label("Add", "group"), add, free,
            Ui.label("Evolution may", "group"), freedom, Ui.label("Files", "group"), files);
    var leftScroll = Ui.scroll(left, 252);
    leftScroll.getStyleClass().add("sidebar");
    setLeft(leftScroll);

    var proposals = new HBox();
    proposals.getStyleClass().add("choice");
    proposals.setMaxWidth(Region.USE_PREF_SIZE);
    for (Proposal p : Proposal.values()) {
      var button = new ToggleButton(p.label);
      button.setMinWidth(Region.USE_PREF_SIZE);
      button.setOnAction(
          e -> {
            button.setSelected(false); // It is a beginning, not a state.
            begin(PlanEditor.propose(ModulePlan.names(robot.sensors()), ModulePlan.names(robot.motors()), p));
          });
      proposals.getChildren().add(button);
    }
    var start = new VBox(3, Ui.label("Begin with", "help"), proposals);
    var head =
        Ui.pair(
            new VBox(2, title, Ui.label("Drag a module to move it. Drag from its dot to another one to connect them.", "soft")),
            start);
    var center = Ui.column(12, "stage", head, map, Ui.label("Values to find, without hidden neurons", "dial-name"), size, problem);
    setCenter(center);
    var foot = Ui.column(8, "foot", wide(Ui.button("Done", "main", done)));
    var right = new BorderPane(Ui.scroll(inspector));
    right.setBottom(foot);
    right.getStyleClass().add("side");
    right.setPrefWidth(320);
    right.setMinWidth(320);
    setRight(right);
    getStyleClass().add("window");
    theme.dark.addListener((o, a, b) -> refresh());
  }

  private static Node wide(javafx.scene.control.Button button) {
    button.setMaxWidth(Double.MAX_VALUE);
    button.setAlignment(Pos.CENTER_LEFT);
    if (button.getStyleClass().contains("main")) {
      button.setAlignment(Pos.CENTER);
    }
    return button;
  }

  /** @param name of the task */
  void show(PlanEditor newPlan, Spec newRobot, String name) {
    robot = newRobot;
    title.setText(name);
    begin(newPlan);
  }

  PlanEditor plan() {
    return plan;
  }

  private void begin(PlanEditor newPlan) {
    plan = newPlan;
    chosen = plan.places().isEmpty() ? null : plan.places().getFirst();
    refresh();
  }

  private void choose(Object next) {
    chosen = next;
    refresh();
  }

  private void changed() {
    refresh();
  }

  /** Does something with the plan and shows the result. */
  private void act(Runnable change) {
    try {
      change.run();
    } catch (IllegalArgumentException e) {
      session.say(Words.problem(e));
    }
    refresh();
  }

  private void refresh() {
    if (plan == null) {
      return;
    }
    map.show(plan, chosen);
    designs.getChildren().clear();
    for (Design d : plan.designs()) {
      int count = plan.places(d).size();
      var dot = new Region();
      dot.setMinSize(12, 12);
      dot.setMaxSize(12, 12);
      dot.setStyle("-fx-background-radius: 3; -fx-background-color: " + web(PlanMap.color(theme, plan, d)) + ";");
      var name = Ui.label(d.name(), "label");
      name.setMaxWidth(Double.MAX_VALUE);
      HBox.setHgrow(name, Priority.ALWAYS);
      name.setWrapText(false);
      var number = Ui.label(count == 1 ? "1 place" : count + " places", "soft");
      number.setWrapText(false);
      number.setMinWidth(Region.USE_PREF_SIZE);
      var row = Ui.row(10, dot, name, number);
      var button = new ToggleButton();
      button.setGraphic(row);
      button.setMaxWidth(Double.MAX_VALUE);
      button.setSelected(chosen instanceof Place p && p.design() == d);
      row.setPrefWidth(190);
      button.setOnAction(e -> choose(plan.places(d).getFirst()));
      designs.getChildren().add(button);
    }
    refreshFree();
    refreshFreedom();
    refreshSize();
    List<String> problems = plan.plan().problems();
    problem.setText(problems.isEmpty() ? "" : problems.getFirst() + (problems.size() > 1 ? ". And " + (problems.size() - 1) + " more" : ""));
    Ui.show(problem, !problems.isEmpty());
    inspector.getChildren().setAll(
        switch (chosen) {
          case Place p when plan.places().contains(p) -> about(p);
          case Link l when plan.links().contains(l) -> about(l);
          case null, default ->
              List.of(Ui.label("Nothing chosen", "heading"), Ui.label("Click a module or a connection.", "soft"));
        });
  }

  private static String web(javafx.scene.paint.Color c) {
    return String.format(
        Locale.ROOT, "#%02X%02X%02X", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255),
        Math.round(c.getBlue() * 255));
  }

  /** What evolution may change in the plan during the run. */
  private void refreshFreedom() {
    ModulePlan.Freedom f = plan.freedom();
    freedom.getChildren().setAll(
        onOff("Split designs", f.split(), on -> plan.setFreedom(new ModulePlan.Freedom(on, f.merge(), f.connections(), f.modules()))),
        onOff("Merge designs", f.merge(), on -> plan.setFreedom(new ModulePlan.Freedom(f.split(), on, f.connections(), f.modules()))),
        onOff("Add connections", f.connections(), on -> plan.setFreedom(new ModulePlan.Freedom(f.split(), f.merge(), on, f.modules()))));
  }

  private Node onOff(String name, boolean value, java.util.function.Consumer<Boolean> change) {
    var on = new SimpleObjectProperty<>(value);
    on.addListener((o, a, b) -> act(() -> change.accept(b)));
    var label = Ui.label(name, "label");
    label.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(label, Priority.ALWAYS);
    return Ui.row(8, label, Ui.choice(on, v -> v ? "On" : "Off", List.of(true, false)));
  }

  private void refreshFree() {
    List<String> motors = plan.freeMotors();
    List<String> sensors = plan.freeSensors();
    free.getChildren().clear();
    if (motors.isEmpty() && sensors.isEmpty()) {
      return;
    }
    free.getChildren().add(Ui.label("In no module", "group"));
    var chips = new FlowPane(5, 5);
    motors.stream().limit(SHOWN).forEach(m -> chips.getChildren().add(chip(m + ", motor", "Give to the chosen module", () -> give(m, true))));
    sensors.stream().limit(Math.max(0, SHOWN - motors.size()))
        .forEach(s -> chips.getChildren().add(chip(s, "Give to the chosen module", () -> give(s, false))));
    free.getChildren().add(chips);
    int more = motors.size() + sensors.size() - chips.getChildren().size();
    free.getChildren().add(
        Ui.label((more > 0 ? "And " + more + " more. " : "") + "Click one to give it to the chosen module.", "help"));
  }

  private void give(String name, boolean motor) {
    if (!(chosen instanceof Place p)) {
      session.say("Choose a module first");
      return;
    }
    act(
        () -> {
          if (motor) {
            plan.giveMotor(p, name);
          } else {
            plan.giveSensor(p, name);
          }
        });
  }

  private static ToggleButton chip(String text, String tip, Runnable action) {
    var chip = new ToggleButton(text);
    chip.setMnemonicParsing(false);
    chip.getStyleClass().addAll("plain", "chip");
    chip.setTooltip(new Tooltip(tip));
    chip.setOnAction(e -> action.run());
    chip.setMaxWidth(212);
    return chip;
  }

  private void refreshSize() {
    int values = plan.plan().places().isEmpty() ? 0 : plan.plan().values();
    int used = robot.sensors().size() - plan.freeSensors().size();
    int all = (used + robot.motors().size() + 1) * robot.motors().size();
    var grid = new GridPane();
    grid.setHgap(14);
    grid.setVgap(6);
    bar(grid, 0, "This plan", values, Math.max(values, all), true);
    bar(grid, 1, "One network", all, Math.max(values, all), false);
    size.getChildren().setAll(grid);
  }

  private void bar(GridPane grid, int row, String name, int value, int most, boolean now) {
    var label = Ui.label(name, "label");
    label.setMinWidth(Region.USE_PREF_SIZE);
    var bar = new Region();
    bar.setMinHeight(9);
    bar.setMaxHeight(9);
    bar.setStyle("-fx-background-radius: 3; -fx-background-color: " + (now ? "-select" : "-faint") + ";");
    var room = new StackPane(bar);
    room.setAlignment(Pos.CENTER_LEFT);
    room.setMinWidth(40);
    bar.maxWidthProperty().bind(room.widthProperty().multiply(most == 0 ? 0 : (double) value / most));
    GridPane.setHgrow(room, Priority.ALWAYS);
    var number = Ui.label(Integer.toString(value), "heading");
    number.setMinWidth(Region.USE_PREF_SIZE);
    grid.addRow(row, label, room, number);
  }

  // ---- What is chosen

  private List<Node> about(Place place) {
    Design design = place.design();
    var nodes = new ArrayList<Node>();
    nodes.add(Ui.label(design.name(), "heading"));
    List<Place> all = plan.places(design);
    nodes.add(
        Ui.label(
            all.size() == 1 ? "Built in once" : "The same network at: " + String.join(", ", all.stream().map(Place::name).toList()),
            "soft"));
    nodes.add(named("Name of the design", text(design.name(), name -> plan.rename(design, name))));
    nodes.add(named("Name of the place", text(place.name(), name -> plan.rename(place, name))));

    var other = new ComboBox<Object>();
    other.getItems().addAll(plan.designs().stream().filter(d -> d.coupling() == design.coupling()).toList());
    if (all.size() > 1) {
      other.getItems().add("A design of its own");
    }
    other.setMaxWidth(Double.MAX_VALUE);
    other.setValue(design);
    other.setConverter(
        new javafx.util.StringConverter<>() {
          @Override
          public String toString(Object o) {
            return o instanceof Design d ? d.name() : String.valueOf(o);
          }

          @Override
          public Object fromString(String text) {
            return null;
          }
        });
    other.setOnAction(
        e -> {
          Object wanted = other.getValue();
          if (wanted != design) {
            act(
                () -> {
                  if (wanted instanceof Design d) {
                    plan.share(place, d);
                  } else {
                    plan.separate(place);
                  }
                });
          }
        });
    nodes.add(named("Design at this place", other));

    if (!design.coupling() || !place.sensors().isEmpty()) {
      nodes.add(Ui.label(design.coupling() ? "Sensors" : "Sensors and motors", "group"));
      var chips = new FlowPane(5, 5);
      place.sensors().forEach(
          s -> chips.getChildren().add(
              chip(PlanEditor.withoutPosition(s) + "  ×", s + ". Click to take it out", () -> act(() -> plan.take(place, s, false)))));
      place.motors().forEach(
          m -> chips.getChildren().add(
              chip(PlanEditor.withoutPosition(m) + ", motor  ×", m + ". Click to take it out", () -> act(() -> plan.take(place, m, true)))));
      nodes.add(chips.getChildren().isEmpty() ? Ui.label("None yet. Click some at the left.", "help") : chips);
    }

    nodes.add(Ui.label("Network", "group"));
    if (design.start() == null) {
      nodes.add(Ui.label("Begins without synapses", "soft"));
    } else {
      var picture = new NetworkView(theme, 270, 150, true, null);
      picture.setMinHeight(150);
      picture.show(design.start(), new String[0]);
      nodes.add(picture);
      nodes.add(Ui.label("Begins with this network: " + Words.count(design.start().synapses().size(), "synapse"), "soft"));
      nodes.add(Ui.button("Begin without synapses", "link", () -> act(() -> plan.setStart(design, null))));
    }
    nodes.add(Ui.button("Take a network from a run", "link", () -> networkFromRun(design)));
    nodes.add(onOff("Evolve this design", design.evolve(), on -> plan.setEvolve(design, on)));
    if (design.evolve()) {
      nodes.add(onOff("Exchange between parents", design.swap(), on -> plan.setSwap(design, on)));
    } else {
      nodes.add(Ui.label("The network stays as it is.", "help"));
    }
    nodes.add(
        Ui.button(
            "Remove this place", "plain",
            () -> {
              chosen = null;
              act(() -> plan.remove(place));
            }));
    return nodes;
  }

  private List<Node> about(Link link) {
    return List.of(
        Ui.label("Connection", "heading"),
        Ui.label(link.one().name() + " and " + link.other().name(), "soft"),
        counter("Signals to " + link.other().name(), link.there(), n -> plan.setSignals(link, n, link.back())),
        counter("Signals to " + link.one().name(), link.back(), n -> plan.setSignals(link, link.there(), n)),
        Ui.button(
            "Remove this connection", "plain",
            () -> {
              chosen = null;
              act(() -> plan.disconnect(link));
            }));
  }

  private Node counter(String name, int value, java.util.function.IntConsumer change) {
    var fewer = Ui.button("−", "plain", () -> act(() -> change.accept(value - 1)));
    var more = Ui.button("+", "plain", () -> act(() -> change.accept(value + 1)));
    fewer.setDisable(value == 0);
    fewer.setAccessibleText("Fewer " + name);
    more.setAccessibleText("More " + name);
    more.setDisable(value >= 9);
    var number = Ui.label(Integer.toString(value), "heading");
    number.setMinWidth(18);
    number.setAlignment(Pos.CENTER);
    var label = Ui.label(name, "label");
    HBox.setHgrow(label, Priority.ALWAYS);
    label.setMaxWidth(Double.MAX_VALUE);
    return Ui.row(8, label, fewer, number, more);
  }

  private static Node named(String name, Region control) {
    return new VBox(3, Ui.label(name, "help"), control);
  }

  private TextField text(String value, java.util.function.Consumer<String> change) {
    TextField field = Ui.field(260);
    field.setText(value);
    Runnable apply =
        () -> {
          if (!field.getText().strip().equals(value) && !field.getText().isBlank()) {
            act(() -> change.accept(field.getText()));
          }
        };
    field.setOnAction(e -> apply.run());
    field.focusedProperty().addListener(
        (o, a, b) -> {
          if (!b) {
            apply.run();
          }
        });
    return field;
  }

  // ---- Files

  private void open() {
    var chooser = new FileChooser();
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Plans, and files of the first NMODE", "*.json", "*.xml"));
    var file = chooser.showOpenDialog(getScene().getWindow());
    if (file != null) {
      read(file.toPath());
    }
  }

  void read(Path file) {
    Spec here = robot;
    session.away(
        () -> ModuleFiles.read(file, here),
        found -> {
          take(found.plan());
          if (!found.notes().isEmpty()) {
            session.say(found.notes().getFirst());
          }
        },
        session::say);
  }

  /** Uses a plan that may be for a robot with other sensors. */
  private void take(ModulePlan found) {
    PlanEditor editor = PlanEditor.of(found);
    editor.adapt(ModulePlan.names(robot.sensors()), ModulePlan.names(robot.motors()));
    begin(editor);
  }

  private void fromRun() {
    chooseRun(this::take);
  }

  private void chooseRun(java.util.function.Consumer<ModulePlan> then) {
    var folder = new DirectoryChooser().showDialog(getScene().getWindow());
    if (folder != null) {
      session.modulesOf(folder.toPath(), then, session::say);
    }
  }

  /** The design with the same name if it fits, or else the first one that does. */
  private void networkFromRun(Design design) {
    chooseRun(
        found -> {
          List<ModulePlan.Design> all = found.designs();
          Genome network =
              java.util.stream.Stream.concat(
                      all.stream().filter(d -> d.name().equals(design.name())), all.stream())
                  .filter(d -> d.coupling() == design.coupling() && d.start() != null && plan.fits(design, d.start()))
                  .map(ModulePlan.Design::start)
                  .findFirst()
                  .orElse(null);
          if (network == null) {
            session.say("That run has no design with as many sensors, motors and signals as \"" + design.name() + "\"");
          } else {
            act(() -> plan.setStart(design, network));
          }
        });
  }

  private void save() {
    var chooser = new FileChooser();
    chooser.setInitialFileName("plan.json");
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Plan (.json)", "*.json"));
    var file = chooser.showSaveDialog(getScene().getWindow());
    if (file != null) {
      ModulePlan now = plan.plan();
      session.save(file.toPath(), to -> ModuleFiles.write(now, to));
    }
  }
}
