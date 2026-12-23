package nmode.windsor;

import javafx.application.Platform;
import javafx.geometry.VPos;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Transform;

/**
 * A resizable drawing in two layers. The lower one is for what takes long and changes seldom, the upper one for what
 * moves. Several calls before the next frame draw only once.
 */
abstract class Drawing extends Region {
  final Theme theme;
  private final Canvas lower = new Canvas();
  private final Canvas upper = new Canvas();
  private boolean lowerWaits;
  private boolean upperWaits;

  Drawing(Theme theme, double prefWidth, double prefHeight) {
    this.theme = theme;
    getChildren().addAll(lower, upper);
    setPrefSize(prefWidth, prefHeight);
    setMinSize(60, 60);
    theme.dark.addListener((o, a, b) -> redraw());
  }

  /** Draws the lower layer. */
  void draw(GraphicsContext g, double w, double h) {}

  /** Draws the upper layer. */
  void drawAbove(GraphicsContext g, double w, double h) {}

  /** Both layers. */
  final void redraw() {
    if (!lowerWaits) {
      lowerWaits = true;
      Platform.runLater(this::drawNow);
    }
  }

  final void redrawAbove() {
    if (!upperWaits && !lowerWaits) {
      upperWaits = true;
      Platform.runLater(
          () -> {
            if (upperWaits) {
              drawAboveNow();
            }
          });
    }
  }

  /** A picture of the lower layer only, twice as fine as on the screen. */
  final WritableImage picture() {
    var settings = new SnapshotParameters();
    settings.setTransform(Transform.scale(2, 2));
    settings.setFill(theme.now().ground());
    upper.setVisible(false);
    try {
      return snapshot(settings, null);
    } finally {
      upper.setVisible(true);
    }
  }

  private void drawNow() {
    lowerWaits = false;
    GraphicsContext g = clear(lower);
    if (g != null) {
      draw(g, lower.getWidth(), lower.getHeight());
      g.restore();
    }
    drawAboveNow();
  }

  private void drawAboveNow() {
    upperWaits = false;
    GraphicsContext g = clear(upper);
    if (g != null) {
      drawAbove(g, upper.getWidth(), upper.getHeight());
      g.restore();
    }
  }

  /** Returns null if there is no room to draw. */
  private static GraphicsContext clear(Canvas canvas) {
    GraphicsContext g = canvas.getGraphicsContext2D();
    g.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
    if (canvas.getWidth() < 20 || canvas.getHeight() < 20) {
      return null;
    }
    g.save();
    return g;
  }

  @Override
  protected void layoutChildren() {
    if (lower.getWidth() != getWidth() || lower.getHeight() != getHeight()) {
      for (Canvas canvas : new Canvas[] {lower, upper}) {
        canvas.setWidth(getWidth());
        canvas.setHeight(getHeight());
      }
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

  static double width(String text, double size) {
    var measured = new Text(text);
    measured.setFont(Theme.font(size));
    return measured.getLayoutBounds().getWidth();
  }

  static void line(GraphicsContext g, double x1, double y1, double x2, double y2, Color color, double width) {
    g.setStroke(color);
    g.setLineWidth(width);
    g.strokeLine(x1, y1, x2, y2);
  }

  /** A small box with one line of text per entry, kept inside the drawing. */
  final void tip(GraphicsContext g, double x, double y, double w, double h, String... lines) {
    double width = 0;
    for (String s : lines) {
      width = Math.max(width, width(s, 13) + 20);
    }
    double height = lines.length * 17 + 12;
    double left = x + 14 + width > w ? x - 14 - width : x + 14;
    double top = Math.clamp(y - height / 2, 2, Math.max(2, h - height - 2));
    g.setFill(theme.now().ink());
    g.fillRoundRect(left, top, width, height, 6, 6);
    for (int i = 0; i < lines.length; i++) {
      text(g, lines[i], left + 10, top + 15 + i * 17, TextAlignment.LEFT, theme.now().panel(), 13);
    }
  }
}
