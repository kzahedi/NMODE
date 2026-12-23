package nmode.windsor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.text.TextAlignment;
import nmode.wallingford.RunFolder.Entry;

/** The latest generation by how it moves: the first two traits of the task are the axes, and darker is fitter. */
final class WaysPlot extends Drawing {
  private static final double LEFT = 64;
  private static final double RIGHT = 20;
  private static final double TOP = 12;
  private static final double BOTTOM = 44;

  private List<Entry> everyone = List.of();
  private List<String> names = List.of();
  /** Classes for each trait, 0 if they are not kept. */
  private int ways;
  private long selected = -1;
  private double mouseX = -1;
  private double mouseY = -1;

  WaysPlot(Theme theme, Consumer<Entry> onChoose) {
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

  /** @param newNames of the traits */
  void show(List<Entry> latest, List<String> newNames, int newWays, Entry chosen) {
    everyone = latest.stream().filter(e -> e.traits().size() >= 2 && Double.isFinite(e.fitness())).toList();
    names = newNames;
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
    return x(e.traits().get(0));
  }

  private double y(Entry e) {
    return y(e.traits().get(1));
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
          g, names.size() < 2 ? "This task does not say how the robot moves" : "This run has no data on how the robot moves",
          w / 2, h / 2, TextAlignment.CENTER, c.soft(), 15);
      return;
    }
    int lines = ways > 0 ? ways : 1;
    for (int i = 0; i <= lines; i++) {
      double at = i / (double) lines;
      line(g, x(at), y(0), x(at), y(1), c.line(), 1);
      line(g, x(0), y(at), x(1), y(at), c.line(), 1);
    }
    for (double tick : new double[] {0, 0.25, 0.5, 0.75, 1}) {
      text(g, Math.round(100 * tick) + "%", x(tick), y(0) + 13, TextAlignment.CENTER, c.soft(), 13);
    }
    for (double tick : new double[] {0, 0.25, 0.5, 1, 2, 5}) {
      text(g, Words.number(tick, tick == 0.25 ? 2 : tick == 0.5 ? 1 : 0), LEFT - 9, y(Words.shareOfRate(tick)), TextAlignment.RIGHT, c.soft(), 13);
    }
    text(g, names.get(0), x(0.5), h - 10, TextAlignment.CENTER, c.soft(), 13);
    g.save();
    g.translate(12, y(0.5));
    g.rotate(-90);
    text(g, names.get(1), 0, 0, TextAlignment.CENTER, c.soft(), 13);
    g.restore();

    double low = everyone.stream().mapToDouble(Entry::fitness).min().orElse(0);
    double high = everyone.stream().mapToDouble(Entry::fitness).max().orElse(1);
    var first = new HashSet<Long>();
    var best = new HashMap<Integer, Entry>();
    for (Entry e : everyone) {
      int cell = cell(e.traits().get(0)) * Math.max(1, ways) + cell(e.traits().get(1));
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
      tip(
          g, x(e), y(e), w, h, "Individual " + e.id(), "Fitness " + Words.number(e.fitness(), 2),
          names.get(0) + ": " + Math.round(100 * e.traits().get(0)) + "%",
          names.get(1) + ": " + Words.number(Words.rateOfShare(e.traits().get(1)), 2),
          "Line of generation " + e.origin());
    }
  }
}
