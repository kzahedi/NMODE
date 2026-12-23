package brightwell.gui.drawingplane;

import brightwell.analyser.Tool;
import java.awt.Color;
import java.awt.Component;
import java.awt.event.WindowListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

/**
 * Takes the place of the old window in the tests, so that Brightwell's tools run without a screen. It keeps what they
 * draw. The class path of the tests comes before that of the old code.
 */
public class DrawingPlane extends Component {
  private static final long serialVersionUID = 1;

  public record Point(double x, double y, Color color) {}

  public record Line(double x0, double y0, double x1, double y1) {}

  public final String title;
  public final transient List<Point> points = new ArrayList<>();
  public final transient List<Line> lines = new ArrayList<>();

  /** The return map runs until the user stops it. */
  public int stopAfter = Integer.MAX_VALUE;

  private final transient Tool tool;

  public DrawingPlane(String name, int width, int height, double[] x, double[] y, Object tool) {
    this(name, width, height, x, y, tool, "");
  }

  public DrawingPlane(String name, int width, int height, double[] x, double[] y, Object tool, String file) {
    title = name;
    this.tool = (Tool) tool;
  }

  public void drawPoint(double x, double y) {
    drawPoint(x, y, Color.black);
  }

  public void drawPoint(double x, double y, Color color) {
    points.add(new Point(x, y, color));
    if (points.size() == stopAfter) {
      tool.stopIt();
    }
  }

  public void drawLine(double x0, double y0, double x1, double y1) {
    lines.add(new Line(x0, y0, x1, y1));
  }

  public void drawLine(double x0, double y0, double x1, double y1, Color color) {
    drawLine(x0, y0, x1, y1);
  }

  public void addWindowListener(WindowListener listener) {}

  public void setUseBigPoints(boolean big) {}

  public void drawFilledCircle(double x, double y, double radius, Color color) {}

  public void drawProgressPointX(double x, Color color) {}

  public void drawProgressPointY(double y, Color color) {}

  public void drawXLine(double x, Color color) {}

  public void drawXLineNoLegend(double x, Color color) {}

  public void drawLegend() {}

  public void drawPeriodLegend(Vector<?> periods, Color[] colors) {}

  public void drawTransientPlotLegend(Vector<?> legend, Color[] colors) {}

  public void setXLabel(String text, String subscript) {}

  public void setYLabel(String text, String subscript) {}
}
