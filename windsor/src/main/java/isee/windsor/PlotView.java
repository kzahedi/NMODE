package isee.windsor;

import isee.brightwell.Basins;
import isee.brightwell.Bifurcation;
import isee.brightwell.Liapunov;
import isee.brightwell.PeriodMap;
import isee.brightwell.ReturnMap;
import isee.brightwell.Transient;
import isee.windsor.Plan.Span;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.IntBinaryOperator;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

/**
 * The picture of a calculation with its axes and its legend. Dragging a rectangle asks for a closer look, a click for
 * the values at that point.
 */
final class PlotView extends Drawing {
  private static final double LEFT = 70;
  private static final double RIGHT = 18;
  private static final double TOP = 10;
  private static final double BOTTOM = 46;
  private static final double ROW = 22;
  /** Shorter movements of the mouse are a click. */
  private static final double DRAG = 6;
  /** From so many points on, a return map is painted as one image. */
  private static final int CLOUD = 20_000;
  private static final double SMALLEST_ROW = 26;
  private static final double HIGHEST_ROW = 170;

  /** One entry of the legend. */
  private record Key(Color color, String text) {}

  private final BiConsumer<Span, Span> zoom;
  private final BiConsumer<Double, Double> pick;
  private Outcome outcome;
  private String[] names = {};
  private Findings findings;
  /** What the axes show, kept because it may need a look at millions of values. */
  private Span spanX;
  private Span spanY;
  private Area area;
  private WritableImage image;
  private Outcome drawn;
  private boolean drawnDark;
  private double drawnWidth;
  private double drawnHeight;
  private Point2D mouse;
  private Point2D from;
  /** In the units of the axes. */
  private Point2D chosen;

  /**
   * @param zoom gets the part to show; null for an axis that cannot be zoomed
   * @param pick gets the values of both axes
   */
  PlotView(Theme theme, BiConsumer<Span, Span> zoom, BiConsumer<Double, Double> pick) {
    super(theme, 700, 520);
    this.zoom = zoom;
    this.pick = pick;
    setCursor(Cursor.CROSSHAIR);
    setOnMouseMoved(e -> move(e.getX(), e.getY()));
    setOnMouseDragged(e -> move(e.getX(), e.getY()));
    setOnMouseExited(
        e -> {
          mouse = null;
          redrawAbove();
        });
    setOnMousePressed(
        e -> {
          boolean inside = area != null && area.contains(e.getX(), e.getY());
          from = inside && e.getButton() == MouseButton.PRIMARY ? new Point2D(e.getX(), e.getY()) : null;
        });
    setOnMouseReleased(e -> release(e.getX(), e.getY()));
  }

  /** @param names of the neurons */
  void show(Outcome next, String[] newNames) {
    outcome = next;
    names = newNames;
    findings = next == null ? null : new Findings(next, newNames);
    spanX = next == null ? null : Area.spanX(next);
    spanY = next == null ? null : Area.spanY(next);
    redraw();
  }

  /** Marks a point in the units of the axes, or none if null. */
  void choose(Point2D point) {
    chosen = point;
    redrawAbove();
  }

  private void move(double x, double y) {
    mouse = new Point2D(x, y);
    redrawAbove();
  }

  private void release(double x, double y) {
    Point2D start = from;
    from = null;
    redrawAbove();
    if (start == null || outcome == null) {
      return;
    }
    double right = area.insideX(x);
    double bottom = area.insideY(y);
    double wide = Math.abs(right - start.getX());
    double high = hasY() ? Math.abs(bottom - start.getY()) : 0;
    if (Math.max(wide, high) < DRAG) {
      pick.accept(area.x(start.getX()), area.y(start.getY()));
      return;
    }
    // A flat rectangle means only the other axis.
    zoom.accept(
        wide < DRAG ? null : span(area.x(Math.min(start.getX(), right)), area.x(Math.max(start.getX(), right))),
        high < DRAG ? null : span(area.y(Math.max(start.getY(), bottom)), area.y(Math.min(start.getY(), bottom))));
  }

  /** With so many digits that nobody sees the difference. */
  static Span span(double low, double high) {
    double unit = Math.pow(10, Math.floor(Math.log10(high - low)) - 3);
    // Dividing by a whole number keeps the digits short.
    double inverse = Math.rint(1 / unit);
    return unit < 1
        ? new Span(Math.rint(low * inverse) / inverse + 0.0, Math.rint(high * inverse) / inverse + 0.0)
        : new Span(Math.rint(low), Math.rint(high));
  }

  private boolean hasY() {
    return !(outcome.data() instanceof Transient) && !(outcome.data() instanceof Basins b && b.y() == null);
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    if (outcome == null) {
      area = null;
      return;
    }
    List<Key> keys = keys();
    double legend = legendHeight(keys, w);
    double width = w - LEFT - RIGHT;
    double height = h - TOP - BOTTOM - legend;
    double left = LEFT;
    double top = TOP;
    if (outcome.plan().tool().isMap() && hasY()) {
      double narrow = Math.min(width, 1.5 * height);
      left += (width - narrow) / 2;
      width = narrow;
    } else if (!hasY() && outcome.data() instanceof Basins) {
      top += Math.max(0, height - 140) / 2;
      height = Math.min(height, 140);
    } else if (outcome.data() instanceof Transient t) {
      height = Math.min(height, HIGHEST_ROW * t.values().length);
    }
    if (width < 40 || height < 40) {
      area = null;
      return;
    }
    area = new Area(left, top, width, height, spanX, spanY);
    g.save();
    if (!(outcome.data() instanceof Transient)) {
      g.beginPath();
      g.rect(left, top, width, height);
      g.clip();
    }
    switch (outcome.data()) {
      case Bifurcation b -> image(g, density(b));
      case PeriodMap p -> image(g, map(p.x().count(), p.y().count(), (c, r) -> argb(theme.look(Findings.look(p.period()[r][c])))));
      case Basins b -> image(g, basins(b));
      case ReturnMap r -> returnMap(g, r);
      case Liapunov l -> exponents(g, l);
      case Transient t -> transients(g, t);
      default -> {}
    }
    g.restore();
    axes(g);
    present(g);
    drawLegend(g, keys, w, h - legend);
  }

  // The pictures

  private void image(GraphicsContext g, WritableImage picture) {
    g.setImageSmoothing(!outcome.plan().tool().isMap());
    Plan plan = outcome.plan();
    // The first and the last value of an axis are in the middle of their pixel, which is only half inside.
    double columns = picture.getWidth();
    double half = area.width() / Math.max(1, columns - 1) / 2;
    if (plan.tool() == Tool.RETURN_MAP) {
      g.drawImage(picture, area.left(), area.top(), area.width(), area.height());
    } else if (plan.tool().isMap()) {
      double rows = picture.getHeight();
      double halfRow = rows == 1 ? 0 : area.height() / (rows - 1) / 2;
      g.drawImage(picture, area.left() - half, area.top() - halfRow, area.width() + 2 * half, area.height() + 2 * halfRow);
    } else {
      g.drawImage(picture, area.left() - half, area.top(), area.width() + 2 * half, area.height());
    }
  }

  private boolean reusable() {
    return image != null && drawn == outcome && drawnDark == theme.dark.get() && drawnWidth == area.width() && drawnHeight == area.height();
  }

  private WritableImage keep(WritableImage made) {
    image = made;
    drawn = outcome;
    drawnDark = theme.dark.get();
    drawnWidth = area.width();
    drawnHeight = area.height();
    return made;
  }

  /** The first row of the values is at the bottom. */
  private WritableImage map(int columns, int rows, IntBinaryOperator color) {
    if (reusable()) {
      return image;
    }
    int[] pixels = new int[columns * rows];
    for (int r = 0; r < rows; r++) {
      for (int c = 0; c < columns; c++) {
        pixels[(rows - 1 - r) * columns + c] = color.applyAsInt(c, r);
      }
    }
    return keep(image(pixels, columns, rows));
  }

  private static WritableImage image(int[] pixels, int columns, int rows) {
    var made = new WritableImage(columns, rows);
    made.getPixelWriter().setPixels(0, 0, columns, rows, PixelFormat.getIntArgbInstance(), pixels, 0, columns);
    return made;
  }

  private static int argb(Color c) {
    return (int) Math.round(c.getOpacity() * 255) << 24
        | (int) Math.round(c.getRed() * 255) << 16
        | (int) Math.round(c.getGreen() * 255) << 8
        | (int) Math.round(c.getBlue() * 255);
  }

  /** Darker where the output is more often. */
  private WritableImage density(Bifurcation b) {
    if (reusable()) {
      return image;
    }
    int columns = b.axis().count();
    int rows = (int) Math.ceil(area.height());
    int[] count = new int[columns * rows];
    for (int c = 0; c < columns; c++) {
      for (double v : b.values()[0][c]) {
        double place = (area.y().to() - v) / area.y().size() * rows;
        if (place >= 0 && place < rows) {
          count[(int) place * columns + c]++;
        }
      }
    }
    int ink = argb(theme.now().ink()) & 0xFFFFFF;
    int steps = b.values()[0][0].length;
    for (int i = 0; i < count.length; i++) {
      double share = count[i] == 0 ? 0 : Math.min(1, 0.4 + 0.6 * Math.sqrt(12.0 * count[i] / steps));
      count[i] = (int) Math.round(255 * share) << 24 | ink;
    }
    return keep(image(count, columns, rows));
  }

  private WritableImage cloud(ReturnMap r) {
    if (reusable()) {
      return image;
    }
    int columns = (int) Math.ceil(area.width());
    int rows = (int) Math.ceil(area.height());
    int[] count = new int[columns * rows];
    for (int i = 0; i < r.x().length; i++) {
      double x = (r.x()[i] - area.x().from()) / area.x().size() * columns;
      double y = (area.y().to() - r.y()[i]) / area.y().size() * rows;
      if (x >= 0 && x < columns && y >= 0 && y < rows) {
        count[(int) y * columns + (int) x]++;
      }
    }
    int ink = argb(theme.now().ink()) & 0xFFFFFF;
    for (int i = 0; i < count.length; i++) {
      count[i] = (int) Math.round(255 * Math.min(1, count[i] * 0.5)) << 24 | ink;
    }
    return keep(image(count, columns, rows));
  }

  private WritableImage basins(Basins b) {
    if (outcome.plan().tool() == Tool.BASINS) {
      return map(
          b.x().count(), b.attractor().length,
          (c, r) -> argb(b.attractor()[r][c] == Basins.NONE ? theme.now().ink() : theme.group(b.attractor()[r][c])));
    }
    double slowest = slowest(b);
    return map(
        b.x().count(), b.steps().length,
        (c, r) -> argb(b.steps()[r][c] == Basins.NONE ? theme.now().faint() : theme.amount(share(b.steps()[r][c], slowest))));
  }

  private static int slowest(Basins b) {
    int slowest = 1;
    for (int[] row : b.steps()) {
      for (int s : row) {
        slowest = Math.max(slowest, s);
      }
    }
    return slowest;
  }

  private static boolean settles(Basins b) {
    return Arrays.stream(b.steps()).flatMapToInt(Arrays::stream).anyMatch(s -> s != Basins.NONE);
  }

  /** Logarithmic, because a few starts take much longer than most. */
  private static double share(double steps, double slowest) {
    return Math.log1p(steps) / Math.log1p(slowest);
  }

  private void returnMap(GraphicsContext g, ReturnMap r) {
    double low = Math.max(area.x().from(), area.y().from());
    double high = Math.min(area.x().to(), area.y().to());
    if (low < high && outcome.plan().neuron() == outcome.plan().other()) {
      line(g, area.px(low), area.py(low), area.px(high), area.py(high), theme.now().line(), 1);
    }
    if (r.x().length > CLOUD) {
      image(g, cloud(r));
      return;
    }
    double size = r.x().length > 1000 ? 2.4 : 5;
    g.setFill(theme.now().ink().deriveColor(0, 1, 1, r.x().length > 1000 ? 0.6 : 0.5));
    for (int i = 0; i < r.x().length; i++) {
      g.fillOval(area.px(r.x()[i]) - size / 2, area.py(r.y()[i]) - size / 2, size, size);
    }
  }

  private void exponents(GraphicsContext g, Liapunov l) {
    int all = l.exponents()[0].length;
    for (int k = Math.min(all, 40) - 1; k >= 0; k--) {
      g.setStroke(k == 0 ? theme.now().ink() : theme.now().faint());
      g.setLineWidth(k == 0 ? 1.8 : 1);
      g.beginPath();
      for (int c = 0; c < l.axis().count(); c++) {
        double x = area.px(l.axis().value(c));
        double y = Math.clamp(area.py(l.exponents()[c][k]), -1e4, 1e4);
        if (c == 0) {
          g.moveTo(x, y);
        } else {
          g.lineTo(x, y);
        }
      }
      g.stroke();
    }
    double zero = area.py(0);
    if (zero > area.top() && zero < area.top() + area.height()) {
      line(g, area.left(), zero, area.left() + area.width(), zero, theme.now().soft(), 1);
      if (zero - area.top() > 24) {
        note(g, "Chaos", area.left() + 10, zero - 12);
      }
      if (area.top() + area.height() - zero > 24) {
        note(g, "Steady state or cycle", area.left() + 10, zero + 12);
      }
    }
  }

  /** Text on top of a picture. */
  private void note(GraphicsContext g, String text, double x, double y) {
    g.setFill(theme.now().ground().deriveColor(0, 1, 1, 0.85));
    g.fillRect(x - 4, y - 9, width(text, 13) + 8, 18);
    text(g, text, x, y, TextAlignment.LEFT, theme.now().soft(), 13);
  }

  private void transients(GraphicsContext g, Transient t) {
    int[] active = Plan.active(outcome.plan().genome());
    int rows = Math.min(active.length, Math.max(1, (int) (area.height() / SMALLEST_ROW)));
    double each = Math.min(HIGHEST_ROW, area.height() / rows);
    int first = (int) Math.max(0, Math.floor(area.x().from()));
    int last = (int) Math.min(t.values()[0].length - 1, Math.ceil(area.x().to()));
    if (outcome.plan().x() != null) {
      int steps = outcome.plan().values().whole("steps");
      double begin = area.insideX(area.px(steps / 4));
      double end = area.insideX(area.px(steps / 2));
      g.setFill(theme.now().line().deriveColor(0, 1, 1, 0.55));
      g.fillRect(begin, area.top(), end - begin, rows * each);
    }
    boolean sigmoid = outcome.plan().genome().transfer() == isee.cholsey.Transfer.SIGMOID;
    for (int r = 0; r < rows; r++) {
      double[] series = t.values()[r];
      double low = sigmoid ? 0 : -1;
      double high = 1;
      for (double v : series) {
        low = Double.isFinite(v) ? Math.min(low, v) : low;
        high = Double.isFinite(v) ? Math.max(high, v) : high;
      }
      var row = new Area(area.left(), area.top() + r * each + 3, area.width(), each - 6, area.x(), new Span(low, high));
      line(g, row.left(), row.py(0), row.left() + row.width(), row.py(0), theme.now().line(), 1);
      g.save();
      g.beginPath();
      g.rect(row.left(), row.top() - 2, row.width(), row.height() + 4);
      g.clip();
      g.setStroke(theme.now().ink());
      g.setLineWidth(1.5);
      g.beginPath();
      for (int s = first; s <= last; s++) {
        double y = row.py(Double.isFinite(series[s]) ? series[s] : 0);
        if (s == first) {
          g.moveTo(row.px(s), y);
        } else {
          g.lineTo(row.px(s), y);
        }
      }
      g.stroke();
      g.restore();
      text(g, names[active[r]], area.left() - 10, row.top() + row.height() / 2, TextAlignment.RIGHT, theme.now().ink(), 13);
    }
  }

  // Around the picture

  private void axes(GraphicsContext g) {
    boolean transients = outcome.data() instanceof Transient;
    double bottom = area.top() + area.height();
    Scale x = Scale.inside(area.x().from(), area.x().to(), (int) Math.clamp(area.width() / 90, 2, 8));
    double before = Double.NEGATIVE_INFINITY;
    for (double v : x.lines()) {
      String number = Words.number(v, x.digits());
      double at = area.px(v);
      line(g, at, bottom, at, bottom + 5, theme.now().faint(), 1);
      double half = width(number, 13) / 2;
      if (at - half > before) {
        text(g, number, at, bottom + 15, TextAlignment.CENTER, theme.now().soft(), 13);
        before = at + half + 8;
      }
    }
    text(g, nameX(), area.left() + area.width() / 2, bottom + 35, TextAlignment.CENTER, theme.now().ink(), 14);
    if (hasY()) {
      Scale y = Scale.inside(area.y().from(), area.y().to(), (int) Math.clamp(area.height() / 60, 2, 8));
      for (double v : y.lines()) {
        double at = area.py(v);
        line(g, area.left() - 5, at, area.left(), at, theme.now().faint(), 1);
        text(g, Words.number(v, y.digits()), area.left() - 9, at, TextAlignment.RIGHT, theme.now().soft(), 13);
      }
      g.save();
      g.translate(area.left() - LEFT + 12, area.top() + area.height() / 2);
      g.rotate(-90);
      text(g, nameY(), 0, 0, TextAlignment.CENTER, theme.now().ink(), 14);
      g.restore();
    }
    if (!transients) {
      g.setStroke(theme.now().faint());
      g.setLineWidth(1);
      g.strokeRect(area.left(), area.top(), area.width(), area.height());
    }
  }

  private String nameX() {
    Plan plan = outcome.plan();
    return switch (outcome.data()) {
      case Transient t -> "Step";
      case ReturnMap r -> "Output of " + names[plan.neuron()];
      default -> plan.x().name(plan.genome(), names);
    };
  }

  private String nameY() {
    Plan plan = outcome.plan();
    return switch (outcome.data()) {
      case Bifurcation b -> "Output of " + names[plan.neuron()];
      case Liapunov l -> "Exponent for each step";
      case ReturnMap r ->
          "Output of " + names[plan.other()] + (r.delay() == 0 ? "" : ", " + Words.count(r.delay(), "step") + " later");
      default -> plan.y().name(plan.genome(), names);
    };
  }

  /** Marks the values that the network has at present. */
  private void present(GraphicsContext g) {
    Plan plan = outcome.plan();
    if (plan.tool().kindsX().isEmpty() || !plan.x().kind().inNetwork()) {
      return;
    }
    double x = area.px(plan.x().value(plan.genome()));
    if (x < area.left() || x > area.left() + area.width()) {
      return;
    }
    if (!plan.tool().isMap()) {
      g.setLineDashes(4, 4);
      line(g, x, area.top(), x, area.top() + area.height(), theme.now().soft(), 1);
      g.setLineDashes();
      double w = width("now", 13);
      note(g, "now", Math.min(x + 6, area.left() + area.width() - w - 6), area.top() + 12);
    } else if (plan.y().kind().inNetwork()) {
      double y = area.py(plan.y().value(plan.genome()));
      if (y >= area.top() && y <= area.top() + area.height()) {
        ring(g, x, y, theme.now().ink());
      }
    }
  }

  private void ring(GraphicsContext g, double x, double y, Color color) {
    g.setStroke(theme.now().panel());
    g.setLineWidth(5);
    g.strokeOval(x - 6, y - 6, 12, 12);
    g.setStroke(color);
    g.setLineWidth(2);
    g.strokeOval(x - 6, y - 6, 12, 12);
  }

  private List<Key> keys() {
    var keys = new ArrayList<Key>();
    Plan plan = outcome.plan();
    switch (outcome.data()) {
      case PeriodMap p -> findings.periods().forEach((look, text) -> keys.add(new Key(theme.look(look), text)));
      case Basins b when plan.tool() == Tool.BASINS -> {
        List<String> lines = findings.attractors();
        for (int i = 0; i < lines.size(); i++) {
          keys.add(new Key(theme.group(i), lines.get(i)));
        }
        if (contains(b.attractor(), Basins.NONE)) {
          keys.add(new Key(theme.now().ink(), "Grows without limit"));
        }
      }
      case Basins b -> {
        int slowest = slowest(b);
        for (int steps : !settles(b) ? new int[] {} : slowest < 4 ? new int[] {0, slowest} : new int[] {0, (int) Math.sqrt(slowest), slowest}) {
          keys.add(new Key(theme.amount(share(steps, slowest)), Words.count(steps, "step")));
        }
        if (contains(b.steps(), Basins.NONE)) {
          keys.add(new Key(theme.now().faint(), "Does not settle"));
        }
      }
      case Liapunov l -> {
        keys.add(new Key(theme.now().ink(), "Largest exponent, which decides"));
        if (l.exponents()[0].length > 1) {
          keys.add(new Key(theme.now().faint(), "The others"));
        }
      }
      case Transient t -> {
        if (plan.x() != null) {
          keys.add(
              new Key(
                  theme.now().line(),
                  plan.x().name(plan.genome(), names) + " is " + Words.exact(plan.values().number("pulse"))));
        }
        int hidden = t.values().length - Math.max(1, (int) ((getHeight() - TOP - BOTTOM - ROW) / SMALLEST_ROW));
        if (hidden > 0) {
          keys.add(new Key(null, hidden + " more neurons do not fit. The table for export has all."));
        }
      }
      default -> {}
    }
    if (!plan.tool().kindsX().isEmpty() && plan.tool().isMap() && plan.x().kind().inNetwork() && plan.y().kind().inNetwork()) {
      keys.add(new Key(null, "The ring is the network as it is"));
    }
    return keys;
  }

  private static boolean contains(int[][] all, int value) {
    for (int[] row : all) {
      for (int v : row) {
        if (v == value) {
          return true;
        }
      }
    }
    return false;
  }

  private static double keyWidth(Key key) {
    return (key.color() == null ? 0 : 20) + width(key.text(), 13) + 22;
  }

  private static double legendHeight(List<Key> keys, double w) {
    double x = LEFT;
    int rows = keys.isEmpty() ? 0 : 1;
    for (Key key : keys) {
      if (x > LEFT && x + keyWidth(key) > w) {
        x = LEFT;
        rows++;
      }
      x += keyWidth(key);
    }
    return rows == 0 ? 0 : rows * ROW + 6;
  }

  private void drawLegend(GraphicsContext g, List<Key> keys, double w, double top) {
    double x = LEFT;
    double y = top + 6 + ROW / 2;
    for (Key key : keys) {
      if (x > LEFT && x + keyWidth(key) > w) {
        x = LEFT;
        y += ROW;
      }
      double text = x;
      if (key.color() != null) {
        g.setFill(key.color());
        g.fillRoundRect(x, y - 7, 14, 14, 3, 3);
        // The colour of a steady state is almost that of the ground.
        g.setStroke(theme.now().faint());
        g.setLineWidth(0.8);
        g.strokeRoundRect(x, y - 7, 14, 14, 3, 3);
        text += 20;
      }
      text(g, key.text(), text, y, TextAlignment.LEFT, theme.now().soft(), 13);
      x += keyWidth(key);
    }
  }

  // Above the picture

  @Override
  void drawAbove(GraphicsContext g, double w, double h) {
    if (outcome == null || area == null) {
      return;
    }
    if (chosen != null) {
      mark(g, area.px(chosen.getX()), area.py(chosen.getY()));
    }
    if (mouse == null) {
      return;
    }
    if (from != null && mouse.distance(from) >= DRAG) {
      double x1 = Math.min(from.getX(), area.insideX(mouse.getX()));
      double x2 = Math.max(from.getX(), area.insideX(mouse.getX()));
      double y1 = hasY() ? Math.min(from.getY(), area.insideY(mouse.getY())) : area.top();
      double y2 = hasY() ? Math.max(from.getY(), area.insideY(mouse.getY())) : area.top() + area.height();
      g.setFill(theme.now().select().deriveColor(0, 1, 1, 0.18));
      g.fillRect(x1, y1, x2 - x1, y2 - y1);
      g.setStroke(theme.now().select());
      g.setLineWidth(1.5);
      g.strokeRect(x1, y1, x2 - x1, y2 - y1);
    } else if (area.contains(mouse.getX(), mouse.getY())) {
      if (!hasBothUnderMouse()) {
        line(g, mouse.getX(), area.top(), mouse.getX(), area.top() + area.height(), theme.now().select(), 1);
      }
      Findings.Point point = findings.at(area.x(mouse.getX()), area.y(mouse.getY()));
      tip(g, mouse.getX(), mouse.getY(), w, h, point.lines().toArray(String[]::new));
    }
  }

  /** Whether the height of the mouse counts, not only its place along the horizontal axis. */
  private boolean hasBothUnderMouse() {
    return outcome.data() instanceof ReturnMap || outcome.plan().tool().isMap() && hasY();
  }

  private void mark(GraphicsContext g, double x, double y) {
    if (x < area.left() || x > area.left() + area.width()) {
      return;
    }
    if (hasBothUnderMouse()) {
      if (y >= area.top() && y <= area.top() + area.height()) {
        ring(g, x, y, theme.now().select());
      }
    } else {
      line(g, x, area.top(), x, area.top() + area.height(), theme.now().select(), 2);
    }
  }
}
