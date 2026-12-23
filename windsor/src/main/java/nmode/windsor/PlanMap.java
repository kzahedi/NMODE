package nmode.windsor;

import java.util.List;
import java.util.function.Consumer;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;
import nmode.wallingford.PlanEditor;
import nmode.wallingford.PlanEditor.Design;
import nmode.wallingford.PlanEditor.Link;
import nmode.wallingford.PlanEditor.Place;

/**
 * A plan of modules, seen from above. A box is a place, and places with the same design have the same colour. Drag a box
 * to move it, and drag from its dot to another box to connect them.
 */
final class PlanMap extends Drawing {
  private static final double WIDTH = 168;
  private static final double HEIGHT = 58;
  private static final double DOT = 7;

  private final boolean small;
  private final Consumer<Object> onChoose;
  private final Runnable onChange;
  private PlanEditor plan;
  /** A place, a link or null. */
  private Object chosen;
  private Place moved;
  private double grabX;
  private double grabY;
  private Place from;
  private double toX;
  private double toY;

  /**
   * @param small a picture without words that cannot be changed
   * @param onChoose gets a place, a link or null
   * @param onChange after a new connection
   */
  PlanMap(Theme theme, double width, double height, boolean small, Consumer<Object> onChoose, Runnable onChange) {
    super(theme, width, height);
    this.small = small;
    this.onChoose = onChoose;
    this.onChange = onChange;
    if (!small) {
      setOnMousePressed(this::press);
      setOnMouseDragged(this::drag);
      setOnMouseReleased(this::release);
      setOnMouseMoved(
          e ->
              setCursor(
                  dotAt(e.getX(), e.getY()) != null ? Cursor.CROSSHAIR
                      : placeAt(e.getX(), e.getY()) != null ? Cursor.OPEN_HAND
                      : linkAt(e.getX(), e.getY()) != null ? Cursor.HAND : Cursor.DEFAULT));
    }
  }

  void show(PlanEditor newPlan, Object newChosen) {
    plan = newPlan;
    chosen = newChosen;
    redraw();
  }

  static Color color(Theme theme, PlanEditor plan, Design design) {
    // The last group colour is a neutral one for everything beyond the first four.
    return theme.group(plan.designs().indexOf(design));
  }

  private double boxWidth() {
    return small ? 26 : WIDTH;
  }

  private double boxHeight() {
    return small ? 13 : HEIGHT;
  }

  private double x(Place p) {
    return boxWidth() / 2 + 4 + p.x() * (getWidth() - boxWidth() - 8);
  }

  private double y(Place p) {
    return boxHeight() / 2 + 4 + (1 - p.y()) * (getHeight() - boxHeight() - 14);
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    if (plan == null) {
      return;
    }
    Theme.Palette c = theme.now();
    if (plan.places().stream().anyMatch(p -> p.x() < 0.3) && plan.places().stream().anyMatch(p -> p.x() > 0.7)) {
      g.setFill(c.line().interpolate(c.ground(), 0.35));
      double body = Math.min(w * 0.22, h * 0.34);
      double length = Math.min(h * 0.8, body * 2.6);
      g.fillOval(w / 2 - body / 2, (h - length) / 2, body, length);
    }
    for (Link l : plan.links()) {
      boolean on = l == chosen;
      g.setLineWidth(small ? 1 : 1 + 0.7 * (l.there() + l.back()));
      g.setStroke(on ? c.select() : c.soft());
      g.strokeLine(x(l.one()), y(l.one()), x(l.other()), y(l.other()));
    }
    for (Place p : plan.places()) {
      box(g, p, c);
    }
    if (!small && plan.places().isEmpty()) {
      text(g, "Add a module, or begin with a proposal", w / 2, h / 2, TextAlignment.CENTER, c.soft(), 15);
    }
  }

  private void box(GraphicsContext g, Place p, Theme.Palette c) {
    double w = boxWidth();
    double h = boxHeight();
    double left = x(p) - w / 2;
    double top = y(p) - h / 2;
    double round = p.design().coupling() ? h : small ? 4 : 12;
    Color color = color(theme, plan, p.design());
    g.setFill(small ? color : c.panel());
    g.fillRoundRect(left, top, w, h, round, round);
    if (small) {
      return;
    }
    boolean on = p == chosen;
    boolean relative = !on && chosen instanceof Place other && other.design() == p.design();
    g.setStroke(on ? c.select() : color);
    g.setLineWidth(on || relative ? 3 : 1.5);
    g.strokeRoundRect(left, top, w, h, round, round);
    g.setFill(color);
    g.fillOval(left + 14, top + 14, 11, 11);
    text(g, shortened(p.design().name(), w - 46, 15), left + 32, top + 20, TextAlignment.LEFT, c.ink(), 15);
    text(g, shortened(p.name(), w - 46, 13), left + 32, top + 39, TextAlignment.LEFT, c.soft(), 13);
    g.setFill(c.panel());
    g.setStroke(c.select());
    g.setLineWidth(2);
    g.fillOval(x(p) - DOT, top + h - DOT, 2 * DOT, 2 * DOT);
    g.strokeOval(x(p) - DOT, top + h - DOT, 2 * DOT, 2 * DOT);
  }

  private static String shortened(String text, double room, double size) {
    String shown = text;
    while (shown.length() > 1 && width(shown, size) > room) {
      shown = shown.substring(0, shown.length() - 2).stripTrailing() + "…";
    }
    return shown;
  }

  @Override
  void drawAbove(GraphicsContext g, double w, double h) {
    if (from != null) {
      Theme.Palette c = theme.now();
      g.setLineDashes(6, 4);
      line(g, x(from), y(from) + boxHeight() / 2, toX, toY, c.select(), 2);
    }
  }

  private Place placeAt(double px, double py) {
    if (plan == null) {
      return null;
    }
    List<Place> places = plan.places();
    for (int i = places.size() - 1; i >= 0; i--) { // The last one is on top.
      Place p = places.get(i);
      if (Math.abs(px - x(p)) <= boxWidth() / 2 && Math.abs(py - y(p)) <= boxHeight() / 2) {
        return p;
      }
    }
    return null;
  }

  private Place dotAt(double px, double py) {
    if (plan == null) {
      return null;
    }
    for (Place p : plan.places()) {
      if (Math.hypot(px - x(p), py - y(p) - boxHeight() / 2) <= DOT + 4) {
        return p;
      }
    }
    return null;
  }

  private Link linkAt(double px, double py) {
    if (plan == null) {
      return null;
    }
    for (Link l : plan.links()) {
      double x1 = x(l.one());
      double y1 = y(l.one());
      double dx = x(l.other()) - x1;
      double dy = y(l.other()) - y1;
      double length = dx * dx + dy * dy;
      double t = length == 0 ? 0 : Math.clamp(((px - x1) * dx + (py - y1) * dy) / length, 0, 1);
      if (Math.hypot(px - x1 - t * dx, py - y1 - t * dy) <= 7) {
        return l;
      }
    }
    return null;
  }

  private void press(MouseEvent e) {
    if (plan == null) {
      return;
    }
    from = dotAt(e.getX(), e.getY());
    if (from != null) {
      toX = e.getX();
      toY = e.getY();
      return;
    }
    moved = placeAt(e.getX(), e.getY());
    if (moved != null) {
      grabX = e.getX() - x(moved);
      grabY = e.getY() - y(moved);
    }
    chosen = moved != null ? moved : linkAt(e.getX(), e.getY());
    redraw();
    onChoose.accept(chosen);
  }

  private void drag(MouseEvent e) {
    if (from != null) {
      toX = e.getX();
      toY = e.getY();
      redrawAbove();
    } else if (moved != null) {
      plan.move(
          moved, (e.getX() - grabX - boxWidth() / 2 - 4) / (getWidth() - boxWidth() - 8),
          1 - (e.getY() - grabY - boxHeight() / 2 - 4) / (getHeight() - boxHeight() - 14));
      redraw();
    }
  }

  private void release(MouseEvent e) {
    if (from != null) {
      Place to = placeAt(e.getX(), e.getY());
      Link link = to == null ? null : plan.connect(from, to);
      from = null;
      redraw();
      if (link != null) {
        chosen = link;
        onChange.run();
        onChoose.accept(link);
      }
    }
    moved = null;
  }
}
