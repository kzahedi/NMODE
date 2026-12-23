package nmode.windsor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.text.TextAlignment;
import nmode.donnington.Trait;
import nmode.wallingford.RunFolder.Entry;

/** The latest generation by what it does: two measures are the axes, and the shade is the fitness. */
final class BehaviourPlot extends Drawing {
  private static final double LEFT = 64;
  private static final double RIGHT = 20;
  private static final double TOP = 12;
  private static final double BOTTOM = 44;

  private List<Entry> everyone = List.of();
  private List<Trait> traits = List.of();
  /** Which traits are the axes. */
  private int across;
  private int up = 1;
  /** Classes for each trait, 0 if they are not kept. */
  private int ways;
  private long selected = -1;
  private double mouseX = -1;
  private double mouseY = -1;

  BehaviourPlot(Theme theme, Consumer<Entry> onChoose) {
    super(theme, 700, 380);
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
          Entry hit = nearest(e.getX(), e.getY());
          if (hit != null) {
            onChoose.accept(hit);
          }
        });
  }

  /** @param newWays into how many classes each of the first two traits is divided, or 0 */
  void show(List<Entry> latest, List<Trait> newTraits, int newAcross, int newUp, int newWays, Entry chosen) {
    // After a change of the measures, the latest generation can still have those from before.
    everyone =
        newTraits.isEmpty()
            ? List.of()
            : latest.stream().filter(e -> e.traits().size() == newTraits.size() && Double.isFinite(e.fitness())).toList();
    traits = newTraits;
    across = Math.min(newAcross, Math.max(0, newTraits.size() - 1));
    up = newUp;
    ways = newWays;
    selected = chosen == null ? -1 : chosen.id();
    redraw();
  }

  private double x(double value) {
    return LEFT + (getWidth() - LEFT - RIGHT) * value;
  }

  private double y(double value) {
    return TOP + (getHeight() - TOP - BOTTOM) * (1 - value);
  }

  private double x(Entry e) {
    return x(e.traits().get(across));
  }

  private double y(Entry e) {
    return y(up < traits.size() ? e.traits().get(up) : 0.5);
  }

  private Entry nearest(double mx, double my) {
    Entry best = null;
    double distance = 12;
    for (Entry e : everyone) {
      double d = Math.hypot(x(e) - mx, y(e) - my);
      if (mx >= 0 && d < distance) {
        distance = d;
        best = e;
      }
    }
    return best;
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    Theme.Palette c = theme.now();
    if (everyone.isEmpty()) {
      text(
          g, traits.isEmpty() ? "Nothing is measured yet. Add measures at the right, under Task and Behaviour"
              : "The next generation will have these measures",
          w / 2, h / 2, TextAlignment.CENTER, c.soft(), 15);
      return;
    }
    boolean second = up < traits.size();
    grid(g, across < 2 ? ways : 0, true, c);
    grid(g, second && up < 2 ? ways : 0, false, c);
    ticks(traits.get(across)).forEach(
        (at, label) -> text(g, label, x(at), y(0) + 13, TextAlignment.CENTER, c.soft(), 13));
    text(g, traits.get(across).name(), x(0.5), h - 10, TextAlignment.CENTER, c.soft(), 13);
    if (second) {
      ticks(traits.get(up)).forEach(
          (at, label) -> text(g, label, LEFT - 9, y(at), TextAlignment.RIGHT, c.soft(), 13));
      g.save();
      g.translate(12, y(0.5));
      g.rotate(-90);
      text(g, traits.get(up).name(), 0, 0, TextAlignment.CENTER, c.soft(), 13);
      g.restore();
    }

    double low = everyone.stream().mapToDouble(Entry::fitness).min().orElse(0);
    double high = everyone.stream().mapToDouble(Entry::fitness).max().orElse(1);
    var first = new HashSet<Long>();
    var best = new HashMap<Integer, Entry>();
    for (Entry e : everyone) {
      int cell = cell(e.traits().get(0)) * Math.max(1, ways) + (e.traits().size() > 1 ? cell(e.traits().get(1)) : 0);
      if (!best.containsKey(cell) || e.afterCosts() > best.get(cell).afterCosts()) {
        best.put(cell, e);
      }
    }
    for (Map.Entry<Integer, Entry> b : best.entrySet()) {
      first.add(b.getValue().id());
    }
    for (int i = everyone.size() - 1; i >= 0; i--) { // The best one is on top.
      Entry e = everyone.get(i);
      double r = first.contains(e.id()) ? 6 : 3.5;
      g.setFill(theme.amount(high > low ? 0.15 + 0.85 * (e.fitness() - low) / (high - low) : 1));
      g.fillOval(x(e) - r, y(e) - r, 2 * r, 2 * r);
      if (first.contains(e.id())) {
        g.setStroke(c.ink());
        g.setLineWidth(1.5);
        g.strokeOval(x(e) - r, y(e) - r, 2 * r, 2 * r);
      }
    }
  }

  /** The borders of the classes, or only the frame. */
  private void grid(GraphicsContext g, int classes, boolean upright, Theme.Palette c) {
    int lines = Math.max(1, classes);
    for (int i = 0; i <= lines; i++) {
      double at = i / (double) lines;
      if (upright) {
        line(g, x(at), y(0), x(at), y(1), c.line(), 1);
      } else {
        line(g, x(0), y(at), x(1), y(at), c.line(), 1);
      }
    }
  }

  /** Round numbers with their place on the axis. */
  static Map<Double, String> ticks(Trait trait) {
    var ticks = new TreeMap<Double, String>();
    if (trait.open()) {
      for (double times : new double[] {0, 0.5, 1, 2, 4, 10}) {
        double value = trait.from() + times * (trait.to() - trait.from());
        ticks.put(trait.share(value), Words.exact(value));
      }
    } else {
      Scale scale = Scale.inside(trait.from(), trait.to(), 5);
      for (double value : scale.lines()) {
        ticks.put(trait.share(value), Words.number(value, scale.digits()));
      }
    }
    return ticks;
  }

  private int cell(double trait) {
    return (int) Math.clamp(trait * ways, 0, Math.max(0, ways - 1));
  }

  @Override
  void drawAbove(GraphicsContext g, double w, double h) {
    Theme.Palette c = theme.now();
    g.setStroke(c.select());
    g.setLineWidth(2);
    everyone.stream().filter(e -> e.id() == selected).forEach(e -> g.strokeOval(x(e) - 9, y(e) - 9, 18, 18));
    Entry e = nearest(mouseX, mouseY);
    if (e != null) {
      g.strokeOval(x(e) - 9, y(e) - 9, 18, 18);
      var lines = new ArrayList<String>(List.of("Individual " + e.id(), "Fitness " + Words.number(e.fitness(), 2)));
      for (int i = 0; i < traits.size(); i++) {
        lines.add(traits.get(i).name() + ": " + Words.number(traits.get(i).value(e.traits().get(i)), 2));
      }
      lines.add("Line of generation " + e.origin());
      tip(g, x(e), y(e), w, h, lines.toArray(String[]::new));
    }
  }
}
