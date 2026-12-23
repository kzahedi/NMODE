package nmode.windsor;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

/** The cart with its pole, or for other tasks every sensor and motor as a bar. */
final class SceneView extends Drawing {
  private static final double CART = 64;

  private Frame frame;

  SceneView(Theme theme) {
    super(theme, 560, 330);
  }

  void show(Frame now) {
    frame = now;
    redraw();
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    if (frame == null) {
      return;
    }
    if (!frame.problem().isEmpty()) {
      // Shown as a text beside the drawing, where it can be read completely.
      return;
    }
    if (frame.pole() != null) {
      pole(g, w, h, frame.pole());
    } else if (frame.spec() != null) {
      bars(g, w, h);
    }
    double seconds = frame.steps() / Player.STEPS_PER_SECOND;
    String time = frame.pole() != null ? Words.number(seconds, 1) + " s" : "Step " + frame.steps();
    text(g, time, 2, 12, TextAlignment.LEFT, theme.now().ink(), 16);
    text(g, "Fitness " + Words.number(frame.fitness(), 2), w - 2, 12, TextAlignment.RIGHT, theme.now().ink(), 16);
    if (frame.finished()) {
      text(g, end(frame), w / 2, 40, TextAlignment.CENTER, theme.now().ink(), 18);
    }
  }

  static String end(Frame frame) {
    PoleState pole = frame.pole();
    String after = Words.number(frame.steps() / Player.STEPS_PER_SECOND, 1) + " seconds";
    if (pole == null) {
      return "Finished after " + Words.count(frame.steps(), "step");
    }
    if (!pole.failed()) {
      return "Balanced to the end, " + after;
    }
    return (pole.leftTheTrack() ? "The cart left the track after " : "The pole fell after ") + after;
  }

  private void pole(GraphicsContext g, double w, double h, PoleState pole) {
    Theme.Palette p = theme.now();
    double scale = Math.min((w - 60) / (2 * pole.track() + 0.8), (h - 96) / 1.12);
    double ground = h - 40;
    double middle = w / 2;
    double end = pole.track() * scale;
    line(g, middle - end - 20, ground, middle + end + 20, ground, p.faint(), 2);
    for (int i = -(int) pole.track(); i <= pole.track(); i++) {
      line(g, middle + i * scale, ground, middle + i * scale, ground + 6, p.faint(), 1);
      text(g, Words.number(i, 0) + " m", middle + i * scale, ground + 18, TextAlignment.CENTER, p.soft(), 13);
    }
    for (int side : new int[] {-1, 1}) {
      line(g, middle + side * end, ground - 26, middle + side * end, ground, p.ink(), 4);
    }
    double x = middle + Math.clamp(pole.x(), -1.1 * pole.track(), 1.1 * pole.track()) * scale;
    double top = ground - 34;
    limits(g, x, top, scale, pole);
    force(g, x, ground - 21, pole);
    g.setFill(p.ink());
    g.fillRoundRect(x - CART / 2, ground - 34, CART, 24, 7, 7);
    g.fillOval(x - 24, ground - 13, 13, 13);
    g.fillOval(x + 11, ground - 13, 13, 13);
    segments(g, x, top, PoleState.LENGTH * scale / pole.angles().length, pole.angles());
  }

  /** The range in which a segment counts as upright. */
  private void limits(GraphicsContext g, double x, double top, double scale, PoleState pole) {
    double reach = 1.02 * PoleState.LENGTH * scale;
    g.setStroke(theme.now().faint());
    g.setLineWidth(1.5);
    g.setLineDashes(4, 5);
    for (int side : new int[] {-1, 1}) {
      g.strokeLine(
          x, top, x + side * reach * Math.sin(pole.angleLimit()), top - reach * Math.cos(pole.angleLimit()));
    }
    g.setLineDashes();
  }

  private void force(GraphicsContext g, double x, double y, PoleState pole) {
    double strength = Math.clamp(pole.force() / pole.maxForce(), -1, 1);
    if (Math.abs(strength) < 0.02) {
      return;
    }
    Color color = strength < 0 ? theme.now().negative() : theme.now().positive();
    double from = x + Math.signum(strength) * (CART / 2 + 6);
    double to = from + strength * 90;
    line(g, from, y, to, y, color, 6);
    g.setFill(color);
    g.fillPolygon(new double[] {to + Math.signum(strength) * 11, to, to}, new double[] {y, y - 8, y + 8}, 3);
  }

  private void segments(GraphicsContext g, double x, double y, double length, double[] angles) {
    Theme.Palette p = theme.now();
    g.setLineCap(StrokeLineCap.ROUND);
    double[] px = new double[angles.length + 1];
    double[] py = new double[angles.length + 1];
    px[0] = x;
    py[0] = y;
    for (int i = 0; i < angles.length; i++) {
      px[i + 1] = px[i] + length * Math.sin(angles[i]);
      py[i + 1] = py[i] - length * Math.cos(angles[i]);
      line(g, px[i], py[i], px[i + 1], py[i + 1], p.ink(), 9);
      line(g, px[i], py[i], px[i + 1], py[i + 1], p.panel(), 5);
    }
    g.setFill(p.ink());
    for (int i = 0; i < angles.length; i++) {
      g.fillOval(px[i] - 5.5, py[i] - 5.5, 11, 11);
    }
  }

  /** A robot with many sensors and motors: smaller bars side by side, without numbers. */
  private void columns(GraphicsContext g, double w, double h) {
    int sensors = frame.sensors().length;
    int all = sensors + frame.motors().length;
    int high = Math.max(1, (int) ((h - 60) / 17));
    int columns = (all + high - 1) / high;
    int rows = (all + columns - 1) / columns;
    double each = (h - 60) / rows;
    double wide = w / columns;
    for (int i = 0; i < all; i++) {
      boolean sensor = i < sensors;
      var channel = sensor ? frame.spec().sensors().get(i) : frame.spec().motors().get(i - sensors);
      double value = sensor ? frame.sensors()[i] : frame.motors()[i - sensors];
      double x = 2 + i / rows * wide;
      double y = 60 + (i % rows + 0.5) * each;
      double half = Math.max(12, wide * 0.14);
      double middle = x + wide - 14 - half;
      double unit = Math.clamp(channel.toUnit(value), -1, 1);
      line(g, middle - half, y, middle + half, y, theme.now().line(), 1);
      line(g, middle, y - each * 0.35, middle, y + each * 0.35, theme.now().faint(), 1);
      g.setFill(sensor ? theme.now().soft() : theme.signed(unit));
      g.fillRect(middle + Math.min(0, unit) * half, y - each * 0.22, Math.abs(unit) * half, each * 0.44);
      String name = NeuronNames.channel(channel);
      double room = middle - half - 8 - x;
      // The end of a name says which leg it is, so the beginning goes.
      while (width(name, 12) > room && name.length() > 4) {
        name = "…" + name.substring(name.startsWith("…") ? 2 : 1).strip();
      }
      text(g, name, x, y, TextAlignment.LEFT, theme.now().ink(), 12);
    }
  }

  private void bars(GraphicsContext g, double w, double h) {
    int sensors = frame.sensors().length;
    int rows = sensors + frame.motors().length;
    double each = Math.min(40, (h - 60) / rows);
    if (each < 18) {
      columns(g, w, h);
      return;
    }
    for (int i = 0; i < rows; i++) {
      boolean sensor = i < sensors;
      var channel = sensor ? frame.spec().sensors().get(i) : frame.spec().motors().get(i - sensors);
      double value = sensor ? frame.sensors()[i] : frame.motors()[i - sensors];
      double y = 60 + (i + 0.5) * each;
      double middle = 150 + (w - 250) / 2;
      double half = (w - 250) / 2;
      double unit = Math.clamp(channel.toUnit(value), -1, 1);
      line(g, middle - half, y, middle + half, y, theme.now().line(), 1);
      line(g, middle, y - each * 0.3, middle, y + each * 0.3, theme.now().faint(), 1);
      g.setFill(sensor ? theme.now().soft() : theme.signed(unit));
      g.fillRect(middle + Math.min(0, unit) * half, y - each * 0.18, Math.abs(unit) * half, each * 0.36);
      text(g, NeuronNames.channel(channel), 2, y, TextAlignment.LEFT, theme.now().ink(), 14);
      text(g, NeuronNames.value(channel, value, false), w - 2, y, TextAlignment.RIGHT, theme.now().soft(), 14);
    }
  }
}
