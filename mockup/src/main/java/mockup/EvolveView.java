package mockup;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import javafx.animation.AnimationTimer;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.ListChangeListener;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Evolution: every individual over time, the current population, the parameters. */
final class EvolveView extends BorderPane {
  private final Session session;
  private final LineagePlot plot;
  private final TableView<Evolution.Score> table = new TableView<>();
  private final Label title = Ui.label("", "title");
  private final Label facts = Ui.label("", "soft");
  private final Button play = Ui.button("Continue", "main", this::toggle);
  private final Map<Settings.Key, Ui.Dial> dials = new EnumMap<>(Settings.Key.class);
  private final Label changes = Ui.label("", "soft");
  private final Button apply = Ui.button("Apply", "main", this::apply);
  private final Button discard = Ui.button("Discard", "plain", this::discard);
  private final SimpleObjectProperty<Integer> speed = new SimpleObjectProperty<>(4);
  private boolean updating;
  private long lastStep;

  EvolveView(Session session) {
    this.session = session;
    plot = new LineagePlot(session);
    buildTable();
    var head = Ui.row(
        10, new VBox(title, facts), Ui.space(), Ui.choice(speed, s -> s + " per second", 1, 4, 20),
        Ui.button("One step", "plain", () -> session.run.get().step()), play);
    var plotHead = Ui.row(
        12, Ui.label("Each dot is one individual. Click one to follow its ancestors.", "soft"), Ui.space(),
        Ui.choice(plot.measure, m -> m.label, LineagePlot.Measure.values()));
    var center = Ui.column(12, "stage", head, plotHead, plot, table);
    VBox.setVgrow(plot, Priority.ALWAYS);
    table.setPrefHeight(270);
    table.setMinHeight(150);
    setCenter(center);
    setRight(parameters());

    ListChangeListener<Evolution.Generation> more = c -> update();
    session.run.addListener((o, a, b) -> {
      a.generations.removeListener(more);
      b.generations.addListener(more);
      a.playing.set(false);
      discard();
      update();
    });
    session.run.get().generations.addListener(more);
    session.selected.addListener((o, a, b) -> {
      plot.redraw();
      selectRow();
    });
    new AnimationTimer() {
      @Override
      public void handle(long now) {
        if (session.run.get().playing.get() && now - lastStep > 1_000_000_000L / speed.get()) {
          lastStep = now;
          session.run.get().step();
        }
      }
    }.start();
    update();
    showChanges();
  }

  void toggle() {
    var playing = session.run.get().playing;
    playing.set(!playing.get());
    update();
  }

  private void update() {
    Session.Run run = session.run.get();
    Evolution.Generation last = run.last();
    title.setText(run.name);
    facts.setText(
        "Pole with 1 segment, generation " + last.number() + ", " + last.scores().size() + " individuals, best "
            + Ui.number(last.best().fitness(), 1));
    play.setText(run.playing.get() ? "Pause" : "Continue");
    updating = true;
    table.getItems().setAll(last.scores());
    updating = false;
    selectRow();
    plot.redraw();
  }

  private void selectRow() {
    updating = true;
    table.getSelectionModel().clearSelection();
    for (int i = 0; i < table.getItems().size(); i++) {
      if (table.getItems().get(i).individual() == session.selected.get()) {
        table.getSelectionModel().select(i);
      }
    }
    updating = false;
  }

  private void buildTable() {
    table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    column("Rank", s -> Integer.toString(table.getItems().indexOf(s) + 1));
    column("Individual", s -> Integer.toString(s.individual().id()));
    column("Fitness", s -> Ui.number(s.fitness(), 1));
    column("After costs", s -> Ui.number(s.afterCosts(), 1));
    column("Age", s -> Integer.toString(session.run.get().last().number() - s.individual().born()));
    column("Neurons", s -> Integer.toString(s.individual().genome().neurons()));
    column("Synapses", s -> Integer.toString(s.individual().genome().synapses().size()));
    column("Parent", s -> s.individual().parent() == null ? "none" : Integer.toString(s.individual().parent().id()));
    table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
      if (!updating && b != null) {
        session.selected.set(b.individual());
      }
    });
  }

  private void column(String name, Function<Evolution.Score, String> value) {
    var column = new TableColumn<Evolution.Score, String>(name);
    column.setCellValueFactory(c -> new SimpleStringProperty(value.apply(c.getValue())));
    column.setSortable(false);
    column.setReorderable(false);
    table.getColumns().add(column);
  }

  private BorderPane parameters() {
    var list = Ui.column(16, "inspector");
    list.getChildren().add(Ui.label("Parameters", "heading"));
    String group = "";
    for (Settings.Key key : Settings.Key.values()) {
      if (!key.group.equals(group)) {
        group = key.group;
        list.getChildren().add(Ui.label(group, "group"));
      }
      var dial = new Ui.Dial(key.label, key.help, key.min, key.max, key.standard, key.digits, v -> showChanges());
      dials.put(key, dial);
      list.getChildren().add(dial);
    }
    var reset = Ui.button("Set all to standard", "link",
        () -> dials.forEach((key, dial) -> dial.slider.setValue(key.standard)));
    list.getChildren().add(reset);
    var foot = Ui.column(8, "foot", changes, Ui.row(8, apply, discard));
    var pane = new BorderPane(Ui.scroll(list, 300));
    pane.setBottom(foot);
    pane.getStyleClass().add("side");
    return pane;
  }

  private void showChanges() {
    int count = 0;
    for (var entry : dials.entrySet()) {
      Settings.Key key = entry.getKey();
      boolean changed = key.round(entry.getValue().slider.getValue()) != session.run.get().settings.get(key);
      entry.getValue().mark(changed);
      count += changed ? 1 : 0;
    }
    changes.setText(count == 0 ? "No changes" : count == 1 ? "1 change, not applied yet" : count + " changes, not applied yet");
    apply.setDisable(count == 0);
    discard.setDisable(count == 0);
  }

  private void apply() {
    dials.forEach((key, dial) -> session.run.get().settings.set(key, dial.slider.getValue()));
    showChanges();
    changes.setText("Applied from generation " + (session.run.get().last().number() + 1));
  }

  private void discard() {
    dials.forEach((key, dial) -> dial.slider.setValue(session.run.get().settings.get(key)));
    showChanges();
  }
}
