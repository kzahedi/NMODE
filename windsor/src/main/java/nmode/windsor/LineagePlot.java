package nmode.windsor;

import nmode.wallingford.RunFolder.Entry;
import java.util.List;
import java.util.function.Consumer;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

/** Every individual of every generation as a dot, with the ancestors of the selected one as a line. */
final class LineagePlot extends Drawing {
  private static final double RIGHT = 92;
  private static final double TOP = 14;
  private static final double BOTTOM = 34;
  /** A new ancestor gets a dot only if it is this far from the last one. */
  private static final double APART = 9;

  final ObjectProperty<History.Measure> measure = new SimpleObjectProperty<>(History.Measure.FITNESS);

  private History history = new History();
  private Entry selected;
  private double mouseX = -1;
  private double mouseY = -1;

  // As drawn last.
  private List<History.Slice> slices = List.of();
  private Scale axis = Scale.of(0, 1, 4, false);
  private int generations;
  private double left = 46;

  private record Hit(Entry entry, double x, double y) {}

  LineagePlot(Theme theme, Consumer<Entry> onChoose) {
    super(theme, 700, 380);
    measure.addListener((o, a, b) -> redraw());
    setOnMouseMoved(
        e -> {
          mouseX = e.getX();
          mouseY = e.getY();
          redrawAbove();
        });
    setOnMouseExited(
        e -> {
          mouseX = -1;
          redrawAbove();
        });
    setOnMouseClicked(
        e -> {
          Hit hit = nearest(e.getX(), e.getY());
          if (hit != null) {
            onChoose.accept(hit.entry());
          }
        });
  }

  void show(History newHistory, Entry newSelected) {
    boolean more = newHistory != history || newHistory.generations() != generations;
    history = newHistory;
    selected = newSelected;
    if (more) {
      redraw();
    } else {
      redrawAbove();
    }
  }

  private double x(double generation) {
    return left + (getWidth() - left - RIGHT) * (generation - 0.5) / Math.max(40, generations);
  }

  private double y(double value) {
    return TOP + (getHeight() - TOP - BOTTOM) * (axis.max() - value) / (axis.max() - axis.min());
  }

  /** Whole numbers would lie on top of each other, so they are spread a little. */
  private double y(Entry e) {
    double value = measure.get().of(e);
    if (measure.get() != History.Measure.FITNESS) {
      value += ((e.id() * 37) % 100 / 100.0 - 0.5) * 0.7;
    }
    return y(Math.max(axis.min(), value));
  }

  private Hit nearest(double mx, double my) {
    Hit best = null;
    double distance = 12;
    for (History.Slice slice : slices) {
      double x = x(slice.generation());
      if (mx < 0 || Math.abs(x - mx) > distance) {
        continue;
      }
      for (Entry e : slice.everyone()) {
        double y = y(e);
        double d = Math.hypot(x - mx, y - my);
        if (d < distance) {
          distance = d;
          best = new Hit(e, x, y);
        }
      }
    }
    return best;
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    History.Measure m = measure.get();
    generations = history.generations();
    slices = history.slices();
    axis = Scale.of(history.low(m), history.high(m), 4, m != History.Measure.FITNESS);
    axes(g, w, h);
    if (generations == 0) {
      return;
    }
    g.setFill(theme.now().soft().deriveColor(0, 1, 1, 0.28));
    double r = Math.clamp(0.35 * (w - left - RIGHT) / Math.max(40, slices.size()), 1, 2);
    for (History.Slice slice : slices) {
      double x = x(slice.generation());
      for (Entry e : slice.everyone()) {
        if (Double.isFinite(e.fitness())) {
          g.fillOval(x - r, y(e) - r, 2 * r, 2 * r);
        }
      }
    }
    int buckets = (int) Math.max(50, (w - left - RIGHT) / 2);
    double mean = curve(g, history.mean(m, buckets), theme.now().soft());
    double best = curve(g, history.best(m, buckets), theme.now().ink());
    // The names stand beside the ends of the curves, but not on each other.
    double middle = (mean + best) / 2;
    if (Math.abs(mean - best) < 16) {
      mean = middle + (mean >= best ? 8 : -8);
      best = middle + (mean >= best ? -8 : 8);
    }
    double end = x(generations) + 9;
    text(g, "Mean", end, mean, TextAlignment.LEFT, theme.now().soft(), 13);
    text(g, "Best", end, best, TextAlignment.LEFT, theme.now().ink(), 13);
  }

  private void axes(GraphicsContext g, double w, double h) {
    List<Double> lines = axis.lines();
    left = 22;
    for (double v : lines) {
      left = Math.max(left, width(Words.number(v, axis.digits()), 13) + 16);
    }
    for (double v : lines) {
      line(g, left, y(v), w - RIGHT, y(v), theme.now().line(), 1);
      text(g, Words.number(v, axis.digits()), left - 9, y(v), TextAlignment.RIGHT, theme.now().soft(), 13);
    }
    int span = Math.max(40, generations);
    double wide = width(Integer.toString(span), 13) + 24;
    int most = (int) Math.max(1, (w - left - RIGHT) / wide);
    int every = (int) Scale.of(0, span, Math.min(8, most), true).step();
    for (int i = every; i <= span; i += every) {
      text(g, Integer.toString(i), x(i), h - BOTTOM + 14, TextAlignment.CENTER, theme.now().soft(), 13);
    }
    double last = x(every * (span / every)) + width(Integer.toString(span), 13) / 2;
    text(g, "Generation", Math.max(w - RIGHT + 12, last + 8), h - BOTTOM + 14, TextAlignment.LEFT, theme.now().soft(), 13);
  }

  /** Returns the height at which it ends. */
  private double curve(GraphicsContext g, History.Curve curve, Color color) {
    g.setStroke(color);
    g.setLineWidth(2);
    g.beginPath();
    double y = y(0);
    for (int i = 0; i < curve.x().length; i++) {
      y = y(curve.y()[i]);
      if (i == 0) {
        g.moveTo(x(curve.x()[i]), y);
      } else {
        g.lineTo(x(curve.x()[i]), y);
      }
    }
    g.stroke();
    return y;
  }

  @Override
  void drawAbove(GraphicsContext g, double w, double h) {
    ancestors(g);
    Hit hit = nearest(mouseX, mouseY);
    if (hit != null) {
      g.setStroke(theme.now().select());
      g.setLineWidth(2);
      g.strokeOval(hit.x() - 6, hit.y() - 6, 12, 12);
      Entry e = hit.entry();
      tip(
          g, hit.x(), hit.y(), w, h, "Individual " + e.id() + ", generation " + e.generation(),
          "Fitness " + Words.number(e.fitness(), 2), Words.count(e.hidden(), "hidden neuron"),
          Words.count(e.synapses(), "synapse"));
    }
  }

  private void ancestors(GraphicsContext g) {
    if (selected == null || generations == 0) {
      return;
    }
    List<History.Point> way = history.ancestors(selected);
    Color color = theme.now().select();
    g.setStroke(color);
    g.setLineWidth(2.5);
    g.beginPath();
    boolean first = true;
    for (History.Point p : way) {
      if (!Double.isFinite(p.entry().fitness())) {
        continue;
      }
      if (first) {
        g.moveTo(x(p.entry().generation()), y(p.entry()));
        first = false;
      } else {
        g.lineTo(x(p.entry().generation()), y(p.entry()));
      }
    }
    g.stroke();
    double last = Double.POSITIVE_INFINITY;
    for (int i = way.size() - 1; i >= 0; i--) {
      Entry e = way.get(i).entry();
      double x = x(e.generation());
      // A dot where an ancestor was born, which on the way back is the last point before the next ancestor.
      boolean birth = i == way.size() - 1 || way.get(i + 1).firstOfAncestor();
      if (i > 0 && !birth || !Double.isFinite(e.fitness()) || i > 0 && Math.abs(x - last) < APART && last < 1e9) {
        continue;
      }
      last = x;
      double r = i == 0 ? 6 : 3.5;
      g.setFill(theme.now().panel());
      g.fillOval(x - r - 1.5, y(e) - r - 1.5, 2 * r + 3, 2 * r + 3);
      g.setFill(color);
      g.fillOval(x - r, y(e) - r, 2 * r, 2 * r);
    }
  }
}
