package mockup;

import static mockup.Drawing.line;
import static mockup.Drawing.text;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.ToDoubleFunction;
import javafx.animation.AnimationTimer;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

/** One network controls the simulator, live. Weights can be changed while it runs. */
final class RunView extends BorderPane {
  private static final int HISTORY = 1000;

  private record Moment(double x, double[] angle, double force) {}

  private final Session session;
  private final SimpleObjectProperty<Integer> segments = new SimpleObjectProperty<>(1);
  private final SimpleObjectProperty<Double> speed = new SimpleObjectProperty<>(1.0);
  private final NetworkView network = new NetworkView(560, 330, false);
  private final Label title = Ui.label("", "title");
  private final Label source = Ui.label("", "soft");
  private final Button play = Ui.button("Pause", "main", this::toggle);
  private final VBox details = Ui.column(14, "inspector");
  private final ArrayDeque<Moment> history = new ArrayDeque<>();
  private final SplittableRandom random = new SplittableRandom(5);
  private SegmentedPole pole = new SegmentedPole(1);
  private Genome original;
  private Genome genome;
  private Genome.Brain brain;
  private int chosen = -1;
  private boolean playing = true;
  private double push;
  private double owed;

  private final Drawing scene = new Drawing(560, 330) {
    @Override
    void draw(GraphicsContext g, double w, double h) {
      drawScene(g, w, h);
    }
  };
  private final Drawing traces = new Drawing(560, 250) {
    @Override
    void draw(GraphicsContext g, double w, double h) {
      drawTraces(g, w, h);
    }
  };

  RunView(Session session) {
    this.session = session;
    network.setId("network");
    network.showActivity(() -> brain == null ? null : brain.state());
    network.onChoose(i -> {
      chosen = i;
      showDetails();
    });
    var head = Ui.row(
        10, new VBox(title, source), Ui.space(), Ui.choice(segments, n -> n == 1 ? "1 segment" : n + " segments", 1, 2, 3),
        Ui.choice(speed, s -> s == 0.25 ? "\u00bc speed" : "Real time", 0.25, 1.0));
    var controls = Ui.row(
        10, Ui.button("Push left", "plain", () -> push = -1), Ui.button("Push right", "plain", () -> push = 1),
        Ui.space(), Ui.button("One step", "plain", this::single), Ui.button("Start again", "plain", this::restart), play);
    var left = Ui.column(12, "stage", head, scene, controls, traces);
    scene.setMinHeight(250);
    VBox.setVgrow(traces, Priority.ALWAYS);
    setCenter(left);

    var right = new VBox(network, Ui.scroll(details, 440));
    right.getStyleClass().add("side");
    network.setPrefSize(440, 400);
    network.setMinHeight(300);
    setRight(right);

    segments.addListener((o, a, b) -> load());
    session.selected.addListener((o, a, b) -> {
      if (segments.get() == 1) {
        load();
      }
    });
    new AnimationTimer() {
      private long before;

      @Override
      public void handle(long now) {
        double seconds = Math.min(0.05, (now - before) / 1e9);
        before = now;
        if (session.mode.get() == Session.Mode.RUN && playing) {
          owed += seconds * speed.get();
          while (owed >= SegmentedPole.DT) {
            owed -= SegmentedPole.DT;
            tick();
          }
          repaint();
        }
      }
    }.start();
    load();
  }

  void toggle() {
    if (pole.failed()) {
      restart();
      playing = true;
    } else {
      playing = !playing;
    }
    play.setText(playing ? "Pause" : "Continue");
  }

  private void load() {
    int n = segments.get();
    original = n == 1 ? session.selected.get().genome() : Genome.prepared(n);
    genome = original;
    chosen = -1;
    title.setText(n == 1 ? "Individual " + session.selected.get().id() : "Prepared controller");
    source.setText(
        n == 1
            ? "Evolved in " + session.run.get().name
            : "Calculated, not evolved");
    pole = new SegmentedPole(n);
    network.show(genome);
    network.choose(-1);
    restart();
  }

  private void restart() {
    pole.start(random, segments.get() == 1 ? 1 : 0.5);
    brain = new Genome.Brain(genome);
    history.clear();
    push = 0;
    play.setText(playing ? "Pause" : "Continue");
    repaint();
  }

  private void single() {
    playing = false;
    play.setText("Continue");
    tick();
    repaint();
  }

  private void tick() {
    if (pole.failed()) {
      play.setText("Start again");
      return;
    }
    double motor = brain.step(pole.sensors());
    pole.step(motor);
    if (push != 0) {
      pole.speed += push * 0.35;
      push = 0;
    }
    history.addLast(new Moment(pole.x, pole.angle.clone(), pole.force));
    if (history.size() > HISTORY) {
      history.removeFirst();
    }
  }

  private void repaint() {
    scene.redraw();
    traces.redraw();
    network.redraw();
  }

  private int changedWeights() {
    int count = 0;
    for (int i = 0; i < genome.synapses().size(); i++) {
      count += genome.synapses().get(i).weight() == original.synapses().get(i).weight() ? 0 : 1;
    }
    return count;
  }

  private void showDetails() {
    details.getChildren().clear();
    if (chosen < 0) {
      details.getChildren().addAll(
          Ui.label("Weights", "heading"),
          Ui.label("Click a connection to change its weight while the network runs.", "soft"),
          legend());
      return;
    }
    Genome.Synapse s = genome.synapses().get(chosen);
    double before = original.synapses().get(chosen).weight();
    var changed = Ui.label("", "soft");
    Runnable count = () -> {
      int n = changedWeights();
      changed.setText(n == 0 ? "Nothing changed" : n == 1 ? "1 weight changed" : n + " weights changed");
    };
    var dial = new Ui.Dial(
        "Weight", "Before: " + Ui.number(before, 2), -10, 10, s.weight(), 2, v -> {
          genome = genome.withWeight(chosen, Math.abs(v - before) < 0.005 ? before : v);
          brain = brain.with(genome);
          network.show(genome);
          count.run();
        });
    count.run();
    details.getChildren().addAll(
        Ui.label(s.from() == s.to() ? genome.name(s.from()) + " to itself" : genome.name(s.from()) + " to "
            + genome.name(s.to()), "heading"),
        dial,
        Ui.row(8, Ui.button("Cut", "plain", () -> dial.slider.setValue(0)),
            Ui.button("Undo", "plain", () -> dial.slider.setValue(before))),
        changed,
        Ui.row(8, Ui.button("Save as new network", "plain", () -> session.notInMockUp("Saving")),
            Ui.button("Undo all changes", "link", this::load)),
        legend());
  }

  private HBox legend() {
    var positive = new Drawing(200, 60) {
      @Override
      void draw(GraphicsContext g, double w, double h) {
        line(g, 3, 18, 34, 18, Theme.now().positive(), 5);
        text(g, "Positive", 44, 18, TextAlignment.LEFT, Theme.now().soft(), 13);
        line(g, 124, 18, 154, 18, Theme.now().negative(), 5);
        text(g, "Negative", 164, 18, TextAlignment.LEFT, Theme.now().soft(), 13);
        text(g, "Thicker lines are larger weights. Neurons show their output.", 0, 44, TextAlignment.LEFT,
            Theme.now().soft(), 13);
      }
    };
    HBox.setHgrow(positive, Priority.ALWAYS);
    return Ui.row(0, positive);
  }

  private void drawScene(GraphicsContext g, double w, double h) {
    var p = Theme.now();
    double scale = Math.min((w - 60) / 5.6, (h - 74) / 1.12);
    double ground = h - 40;
    double middle = w / 2;
    double end = SegmentedPole.TRACK * scale;
    line(g, middle - end - 20, ground, middle + end + 20, ground, p.faint(), 2);
    for (int i = -2; i <= 2; i++) {
      line(g, middle + i * scale, ground, middle + i * scale, ground + 6, p.faint(), 1);
      text(g, Ui.number(i, 0) + " m", middle + i * scale, ground + 18, TextAlignment.CENTER, p.soft(), 13);
    }
    for (int side : new int[] {-1, 1}) {
      line(g, middle + side * end, ground - 26, middle + side * end, ground, p.ink(), 4);
    }
    double x = middle + Math.clamp(pole.x, -2.6, 2.6) * scale;
    double top = ground - 34;
    // The range in which the pole counts as upright.
    double reach = 1.02 * scale;
    g.setStroke(p.line());
    g.setLineWidth(1.5);
    g.setLineDashes(4, 5);
    for (int side : new int[] {-1, 1}) {
      g.strokeLine(x, top, x + side * reach * Math.sin(pole.maxAngle), top - reach * Math.cos(pole.maxAngle));
    }
    g.setLineDashes();
    // Motor force, as long as it is strong.
    double strength = pole.force / pole.maxForce;
    double from = x + Math.signum(strength) * 38;
    double to = from + strength * 90;
    if (Math.abs(strength) > 0.02) {
      Color color = strength < 0 ? p.negative() : p.positive();
      line(g, from, ground - 21, to, ground - 21, color, 6);
      double head = Math.signum(strength) * 11;
      g.setFill(color);
      g.fillPolygon(new double[] {to + head, to, to}, new double[] {ground - 21, ground - 29, ground - 13}, 3);
    }
    g.setFill(p.ink());
    g.fillRoundRect(x - 32, ground - 34, 64, 24, 7, 7);
    g.fillOval(x - 24, ground - 13, 13, 13);
    g.fillOval(x + 11, ground - 13, 13, 13);
    g.setLineCap(StrokeLineCap.ROUND);
    double px = x;
    double py = top;
    double length = scale / pole.segments;
    for (int i = 0; i < pole.segments; i++) {
      double nx = px + length * Math.sin(pole.angle[i]);
      double ny = py - length * Math.cos(pole.angle[i]);
      line(g, px, py, nx, ny, p.ink(), 9);
      line(g, px, py, nx, ny, p.panel(), 5);
      px = nx;
      py = ny;
    }
    px = x;
    py = top;
    for (int i = 0; i < pole.segments; i++) {
      g.setFill(p.ink());
      g.fillOval(px - 5.5, py - 5.5, 11, 11);
      px += length * Math.sin(pole.angle[i]);
      py -= length * Math.cos(pole.angle[i]);
    }
    text(g, Ui.number(pole.time, 1) + " s", 2, 12, TextAlignment.LEFT, p.ink(), 16);
    if (pole.failed()) {
      String why = Math.abs(pole.x) > SegmentedPole.TRACK ? "The cart left the track" : "The pole fell";
      text(g, why + " after " + Ui.number(pole.time, 1) + " seconds", w / 2, 14, TextAlignment.CENTER, p.ink(), 18);
    }
  }

  private void drawTraces(GraphicsContext g, double w, double h) {
    var rows = new ArrayList<Row>();
    rows.add(new Row("Position", "m", SegmentedPole.TRACK, List.of(m -> m.x)));
    var angles = new ArrayList<ToDoubleFunction<Moment>>();
    for (int i = 0; i < pole.segments; i++) {
      int k = i;
      angles.add(m -> k < m.angle.length ? Math.toDegrees(m.angle[k]) : 0);
    }
    rows.add(new Row(pole.segments == 1 ? "Angle" : "Angles", "\u00b0", Math.toDegrees(pole.maxAngle), angles));
    rows.add(new Row("Force", "N", pole.maxForce, List.of(m -> m.force)));
    double each = (h - 20) / rows.size();
    for (int i = 0; i < rows.size(); i++) {
      drawRow(g, rows.get(i), i * each, each - 12, w, i == rows.size() - 1);
    }
    text(g, "10 s ago", 112, h - 8, TextAlignment.LEFT, Theme.now().soft(), 13);
    text(g, "now", w - 4, h - 8, TextAlignment.RIGHT, Theme.now().soft(), 13);
  }

  private record Row(String name, String unit, double range, List<ToDoubleFunction<Moment>> values) {}

  private void drawRow(GraphicsContext g, Row row, double top, double height, double w, boolean signed) {
    var p = Theme.now();
    double left = 112;
    double middle = top + height / 2;
    line(g, left, middle, w - 4, middle, p.line(), 1);
    text(g, row.name(), 2, middle - 9, TextAlignment.LEFT, p.ink(), 14);
    if (history.isEmpty()) {
      return;
    }
    double latest = row.values().getFirst().applyAsDouble(history.getLast());
    text(g, Ui.number(latest, row.range() > 9 ? 1 : 2) + " " + row.unit(), 2, middle + 9, TextAlignment.LEFT, p.soft(), 14);
    double perStep = (w - 4 - left) / HISTORY;
    for (int k = 0; k < row.values().size(); k++) {
      int i = HISTORY - history.size();
      double px = 0;
      double py = 0;
      double before = 0;
      Color plain = k == 0 ? p.ink() : k == 1 ? p.soft() : p.faint();
      g.setLineWidth(2);
      for (Moment m : history) {
        double v = Math.clamp(row.values().get(k).applyAsDouble(m) / row.range(), -1, 1);
        double x = left + i++ * perStep;
        double y = middle - v * height / 2;
        if (px > 0) {
          g.setStroke(!signed ? plain : v + before < 0 ? p.negative() : p.positive());
          g.strokeLine(px, py, x, y);
        }
        px = x;
        py = y;
        before = v;
      }
    }
  }
}
