package mockup;

import javafx.application.Platform;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

/** A resizable canvas that redraws when its size, the theme or its data changes. */
abstract class Drawing extends Region {
  private final Canvas canvas = new Canvas();
  private boolean waiting;

  Drawing(double prefWidth, double prefHeight) {
    getChildren().add(canvas);
    setPrefSize(prefWidth, prefHeight);
    setMinSize(60, 60);
    Theme.DARK.addListener((o, a, b) -> redraw());
  }

  abstract void draw(GraphicsContext g, double w, double h);

  /** Several calls before the next frame draw only once. */
  final void redraw() {
    if (!waiting) {
      waiting = true;
      Platform.runLater(this::drawNow);
    }
  }

  private void drawNow() {
    waiting = false;
    GraphicsContext g = canvas.getGraphicsContext2D();
    g.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
    if (canvas.getWidth() > 20 && canvas.getHeight() > 20) {
      g.save();
      draw(g, canvas.getWidth(), canvas.getHeight());
      g.restore();
    }
  }

  @Override
  protected void layoutChildren() {
    if (canvas.getWidth() != getWidth() || canvas.getHeight() != getHeight()) {
      canvas.setWidth(getWidth());
      canvas.setHeight(getHeight());
      drawNow();
    }
  }

  static void text(GraphicsContext g, String text, double x, double y, TextAlignment align, Color color, double size) {
    g.setFill(color);
    g.setFont(Theme.font(size));
    g.setTextAlign(align);
    g.setTextBaseline(VPos.CENTER);
    g.fillText(text, x, y);
  }

  static void line(GraphicsContext g, double x1, double y1, double x2, double y2, Color color, double width) {
    g.setStroke(color);
    g.setLineWidth(width);
    g.strokeLine(x1, y1, x2, y2);
  }

  /** A small box with one line of text per entry, kept inside the drawing. */
  static void tip(GraphicsContext g, double x, double y, double w, double h, String... lines) {
    double width = 0;
    for (String s : lines) {
      width = Math.max(width, s.length() * 6.4 + 20);
    }
    double height = lines.length * 17 + 12;
    double left = x + 14 + width > w ? x - 14 - width : x + 14;
    double top = Math.clamp(y - height / 2, 2, Math.max(2, h - height - 2));
    g.setFill(Theme.now().ink());
    g.fillRoundRect(left, top, width, height, 6, 6);
    for (int i = 0; i < lines.length; i++) {
      text(g, lines[i], left + 10, top + 15 + i * 17, TextAlignment.LEFT, Theme.now().panel(), 13);
    }
  }
}
