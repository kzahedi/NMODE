package nmode.windsor;

import java.util.List;
import java.util.function.Consumer;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseEvent;
import javafx.scene.text.TextAlignment;
import nmode.wallingford.RunFolder.Entry;

/**
 * The family tree of those who have children in the next generation, back to the very first network. Everyone is a
 * horizontal line from birth on, which begins at the line of the parent. After a crossover, a dashed line comes from the
 * second parent. Brighter or darker, depending on the theme, is fitter.
 */
final class FamilyPlot extends Drawing {
  private static final double LEFT = 20;
  private static final double RIGHT = 24;
  private static final double TOP = 34;
  private static final double BOTTOM = 34;

  private History.Family family = new History.Family(List.of(), 0);
  private List<Entry> latest = List.of();
  private long selected = -1;
  private double low;
  private double high = 1;
  private double mouseX = -1;
  private double mouseY = -1;

  FamilyPlot(Theme theme, Consumer<Entry> onChoose) {
    super(theme, 700, 380);
    setOnMouseMoved(
        e -> {
          at(e);
          redrawAbove();
        });
    setOnMouseExited(
        e -> {
          mouseX = -1;
          redrawAbove();
        });
    setOnMouseClicked(
        e -> {
          at(e);
          History.Relative hit = nearest();
          if (hit != null) {
            latest.stream().filter(l -> l.id() == hit.id()).findFirst().ifPresent(onChoose);
          }
        });
  }

  private void at(MouseEvent e) {
    mouseX = e.getX();
    mouseY = e.getY();
  }

  void show(History history, List<Entry> now, Entry chosen) {
    if (now != latest || history.generations() != family.generations()) {
      latest = now;
      family = history.family(now);
      double[] fitness =
          family.everyone().stream().mapToDouble(History.Relative::fitness).filter(Double::isFinite).toArray();
      low = Math.max(0, java.util.Arrays.stream(fitness).min().orElse(0));
      high = java.util.Arrays.stream(fitness).max().orElse(1);
    }
    selected = chosen == null ? -1 : chosen.id();
    redraw();
  }

  private double x(double generation) {
    return LEFT + (getWidth() - LEFT - RIGHT) * generation / Math.max(1, family.generations());
  }

  private double y(int row) {
    return TOP + (getHeight() - TOP - BOTTOM) * (row + 0.5) / Math.max(1, family.everyone().size());
  }

  private History.Relative nearest() {
    History.Relative best = null;
    double distance = 14;
    List<History.Relative> all = family.everyone();
    for (int row = 0; mouseX >= 0 && row < all.size(); row++) {
      History.Relative r = all.get(row);
      double dx = Math.max(0, Math.max(x(r.born()) - mouseX, mouseX - x(r.last())));
      double d = Math.hypot(dx, y(row) - mouseY);
      if (d < distance) {
        distance = d;
        best = r;
      }
    }
    return best;
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    Theme.Palette c = theme.now();
    List<History.Relative> all = family.everyone();
    if (all.isEmpty()) {
      text(g, "Nobody yet", w / 2, h / 2, TextAlignment.CENTER, c.soft(), 15);
      return;
    }
    for (double tick : Scale.of(0, family.generations(), 8, true).lines()) {
      if (tick <= family.generations()) {
        line(g, x(tick), TOP, x(tick), h - BOTTOM, c.line(), 1);
        text(g, Words.number(tick, 0), x(tick), h - BOTTOM + 15, TextAlignment.CENTER, c.soft(), 13);
      }
    }
    double thick = Math.clamp((h - TOP - BOTTOM) / all.size() * 0.5, 1, 3);
    for (int row = 0; row < all.size(); row++) {
      branch(g, row, theme.amount(high > low ? 0.25 + 0.75 * (all.get(row).fitness() - low) / (high - low) : 1), thick);
    }
    for (int row = 0; row < all.size(); row++) {
      second(g, row, c.soft(), 1);
    }
    for (int row = rowOf(selected); row >= 0; row = all.get(row).parentRow()) {
      branch(g, row, c.select(), Math.max(2, thick));
      second(g, row, c.select(), 1.5);
    }
    int living = (int) all.stream().filter(History.Relative::living).count();
    text(
        g, Words.count(living, "individual") + " with children, all from " + Words.count(family.linesBefore(10), "ancestor")
            + " ten generations ago"
            + (family.crossovers() == 0 ? "" : ". Dashed: " + Words.count(family.crossovers(), "crossover")),
        LEFT, 14, TextAlignment.LEFT, c.soft(), 13);
  }

  private void branch(GraphicsContext g, int row, javafx.scene.paint.Color color, double width) {
    History.Relative r = family.everyone().get(row);
    if (r.parentRow() >= 0) {
      line(g, x(r.born()), y(r.parentRow()), x(r.born()), y(row), color, width);
    }
    line(g, x(r.born()), y(row), x(r.last()), y(row), color, width);
    if (r.living()) {
      g.setFill(color);
      g.fillOval(x(r.last()) - width - 1, y(row) - width - 1, 2 * width + 2, 2 * width + 2);
    }
  }

  /** From the second parent to the birth of the child. */
  private void second(GraphicsContext g, int row, javafx.scene.paint.Color color, double width) {
    History.Relative r = family.everyone().get(row);
    if (r.mateRow() >= 0) {
      g.setLineDashes(3, 3);
      line(g, x(r.born()), y(r.mateRow()), x(r.born()), y(row), color, width);
      g.setLineDashes();
      g.setFill(color);
      g.fillOval(x(r.born()) - 2, y(r.mateRow()) - 2, 4, 4);
    }
  }

  private int rowOf(long id) {
    List<History.Relative> all = family.everyone();
    for (int row = 0; row < all.size(); row++) {
      if (all.get(row).id() == id) {
        return row;
      }
    }
    return -1;
  }

  @Override
  void drawAbove(GraphicsContext g, double w, double h) {
    History.Relative r = nearest();
    if (r == null) {
      return;
    }
    List<History.Relative> all = family.everyone();
    for (int row = rowOf(r.id()); row >= 0; row = all.get(row).parentRow()) {
      branch(g, row, theme.now().ink(), 2);
      second(g, row, theme.now().ink(), 1.5);
    }
    tip(
        g, Math.clamp(mouseX, x(r.born()), x(r.last())), y(rowOf(r.id())), w, h, "Individual " + r.id(),
        "Fitness " + (Double.isFinite(r.fitness()) ? Words.number(r.fitness(), 2) : "unknown"),
        "Born in generation " + r.born(),
        r.parentRow() < 0 ? "The very first network"
            : r.mateRow() < 0 ? "Parent " + all.get(r.parentRow()).id()
                : "Crossover of " + all.get(r.parentRow()).id() + " and " + all.get(r.mateRow()).id());
  }
}
