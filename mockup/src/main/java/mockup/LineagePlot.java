package mockup;

import java.util.List;
import java.util.function.ToDoubleFunction;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

/** Every individual of every generation as a dot, with the ancestors of the selected one as a line. */
final class LineagePlot extends Drawing {
  enum Measure {
    FITNESS("Fitness", Evolution.Score::fitness),
    NEURONS("Neurons", s -> s.individual().genome().neurons()),
    SYNAPSES("Synapses", s -> s.individual().genome().synapses().size());

    final String label;
    final ToDoubleFunction<Evolution.Score> of;

    Measure(String label, ToDoubleFunction<Evolution.Score> of) {
      this.label = label;
      this.of = of;
    }
  }

  private static final double LEFT = 46;
  private static final double RIGHT = 84;
  private static final double TOP = 14;
  private static final double BOTTOM = 34;

  final ObjectProperty<Measure> measure = new SimpleObjectProperty<>(Measure.FITNESS);
  private final Session session;
  private double mouseX = -1;
  private double mouseY = -1;

  LineagePlot(Session session) {
    super(700, 380);
    this.session = session;
    measure.addListener((o, a, b) -> redraw());
    setOnMouseMoved(e -> {
      mouseX = e.getX();
      mouseY = e.getY();
      redraw();
    });
    setOnMouseExited(e -> {
      mouseX = -1;
      redraw();
    });
    setOnMouseClicked(e -> {
      Hit hit = nearest(e.getX(), e.getY());
      if (hit != null) {
        session.selected.set(hit.score().individual());
      }
    });
  }

  private record Hit(int generation, Evolution.Score score, double x, double y) {}

  private List<Evolution.Generation> generations() {
    return session.run.get().generations;
  }

  private double max() {
    if (measure.get() == Measure.FITNESS) {
      return 100;
    }
    double max = 8;
    for (var generation : generations()) {
      for (var score : generation.scores()) {
        max = Math.max(max, measure.get().of.applyAsDouble(score));
      }
    }
    return max + 1;
  }

  private double x(int generation) {
    int span = Math.max(40, generations().size());
    return LEFT + (getWidth() - LEFT - RIGHT) * (generation - 0.5) / span;
  }

  private double y(double value, double max) {
    return TOP + (getHeight() - TOP - BOTTOM) * (1 - value / max);
  }

  /** Whole numbers would lie on top of each other, so they are spread a little. */
  private double y(Evolution.Score score, double max) {
    double value = measure.get().of.applyAsDouble(score);
    if (measure.get() != Measure.FITNESS) {
      value += ((score.individual().id() * 37) % 100 / 100.0 - 0.5) * 0.7;
    }
    return y(value, max);
  }

  private Hit nearest(double mx, double my) {
    if (mx < 0) {
      return null;
    }
    double max = max();
    Hit best = null;
    double distance = 12;
    for (var generation : generations()) {
      double x = x(generation.number());
      if (Math.abs(x - mx) > distance) {
        continue;
      }
      for (var score : generation.scores()) {
        double y = y(score, max);
        double d = Math.hypot(x - mx, y - my);
        if (d < distance) {
          distance = d;
          best = new Hit(generation.number(), score, x, y);
        }
      }
    }
    return best;
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    double max = max();
    axes(g, w, h, max);
    Color dot = Theme.now().soft().deriveColor(0, 1, 1, 0.28);
    g.setFill(dot);
    double r = generations().size() > 150 ? 1.5 : 2;
    for (var generation : generations()) {
      double x = x(generation.number());
      for (var score : generation.scores()) {
        g.fillOval(x - r, y(score, max) - r, 2 * r, 2 * r);
      }
    }
    curve(g, w, max, true);
    curve(g, w, max, false);
    ancestors(g, max);
    Hit hit = nearest(mouseX, mouseY);
    if (hit != null) {
      g.setStroke(Theme.now().select());
      g.setLineWidth(2);
      g.strokeOval(hit.x() - 6, hit.y() - 6, 12, 12);
      Evolution.Individual i = hit.score().individual();
      tip(g, hit.x(), hit.y(), w, h, "Individual " + i.id() + ", generation " + hit.generation(),
          "Fitness " + Ui.number(hit.score().fitness(), 1),
          i.genome().neurons() + " neurons, " + i.genome().synapses().size() + " synapses",
          "Click to follow its ancestors");
    }
  }

  private void axes(GraphicsContext g, double w, double h, double max) {
    double step = max > 50 ? 25 : max > 12 ? 5 : 2;
    for (double v = 0; v <= max; v += step) {
      line(g, LEFT, y(v, max), w - RIGHT, y(v, max), Theme.now().line(), 1);
      text(g, Ui.number(v, 0), LEFT - 9, y(v, max), TextAlignment.RIGHT, Theme.now().soft(), 13);
    }
    int span = Math.max(40, generations().size());
    int every = span > 250 ? 50 : span > 100 ? 20 : 10;
    for (int i = every; i <= span; i += every) {
      text(g, Integer.toString(i), x(i), h - BOTTOM + 14, TextAlignment.CENTER, Theme.now().soft(), 13);
    }
    text(g, "Generation", w - RIGHT + 6, h - BOTTOM + 14, TextAlignment.LEFT, Theme.now().soft(), 13);
  }

  private void curve(GraphicsContext g, double w, double max, boolean mean) {
    g.setStroke(mean ? Theme.now().faint() : Theme.now().ink());
    g.setLineWidth(2);
    g.beginPath();
    double y = 0;
    for (var generation : generations()) {
      double value =
          mean
              ? generation.scores().stream().mapToDouble(measure.get().of).average().orElse(0)
              : measure.get().of.applyAsDouble(generation.best());
      y = y(value, max);
      g.lineTo(x(generation.number()), y);
    }
    g.stroke();
    text(g, mean ? "Mean" : "Best", x(generations().size()) + 9, y, TextAlignment.LEFT,
        mean ? Theme.now().soft() : Theme.now().ink(), 13);
  }

  private void ancestors(GraphicsContext g, double max) {
    Evolution.Individual i = session.selected.get();
    if (i == null) {
      return;
    }
    List<Evolution.Generation> all = generations();
    int start = all.size();
    while (start > 0 && !all.get(start - 1).of().containsKey(i)) {
      start--;
    }
    if (start == 0) {
      return;
    }
    Color color = Theme.now().select();
    g.setStroke(color);
    g.setLineWidth(2.5);
    g.beginPath();
    for (int n = start; n > 0 && i != null; n--) {
      g.lineTo(x(n), y(all.get(n - 1).of().get(i), max));
      if (i.born() == n) {
        i = i.parent();
      }
    }
    g.stroke();
    // A dot where a new ancestor was born.
    i = session.selected.get();
    for (int n = start; n > 0 && i != null; n--) {
      if (i.born() == n || n == start) {
        double r = n == start ? 6 : 3.5;
        double y = y(all.get(n - 1).of().get(i), max);
        g.setFill(Theme.now().panel());
        g.fillOval(x(n) - r - 1.5, y - r - 1.5, 2 * r + 3, 2 * r + 3);
        g.setFill(color);
        g.fillOval(x(n) - r, y - r, 2 * r, 2 * r);
      }
      if (i.born() == n) {
        i = i.parent();
      }
    }
  }
}
