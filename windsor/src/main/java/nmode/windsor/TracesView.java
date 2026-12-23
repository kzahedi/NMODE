package nmode.windsor;

import nmode.cholsey.Transfer;
import nmode.donnington.Channel;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

/** The last steps as curves, one row for each sensor and motor, or one for each neuron. */
final class TracesView extends Drawing {
  /** What to show. */
  enum Kind {
    BODY("Sensors and motors"),
    NEURONS("Outputs of neurons");

    final String label;

    Kind(String label) {
      this.label = label;
    }
  }

  private static final double ROW = 38;
  private static final double LEFT = 112;
  private static final double BOTTOM = 22;

  /**
   * One curve.
   *
   * @param signed whether its colour says which sign it has
   */
  private record Row(String name, String value, int index, double min, double max, boolean signed) {}

  private final Traces traces;
  private final float[] values = new float[Traces.STEPS];
  private Frame frame;
  private String[] names = {};
  private Kind kind = Kind.BODY;

  TracesView(Theme theme, Traces traces) {
    super(theme, 560, 250);
    this.traces = traces;
  }

  void show(Frame now, String[] neuronNames, Kind newKind) {
    frame = now;
    names = neuronNames;
    kind = newKind;
    setMinHeight(rows().size() * ROW + BOTTOM);
    redraw();
  }

  private List<Row> rows() {
    var rows = new ArrayList<Row>();
    if (frame == null || frame.spec() == null) {
      return rows;
    }
    int sensors = frame.sensors().length;
    int motors = frame.motors().length;
    if (kind == Kind.BODY) {
      for (int i = 0; i < sensors + motors; i++) {
        boolean sensor = i < sensors;
        Channel channel = sensor ? frame.spec().sensors().get(i) : frame.spec().motors().get(i - sensors);
        double value = sensor ? frame.sensors()[i] : frame.motors()[i - sensors];
        rows.add(
            new Row(
                NeuronNames.channel(channel), NeuronNames.value(channel, value, frame.pole() != null), i,
                channel.min(), channel.max(), !sensor));
      }
      return rows;
    }
    double min = frame.genome().transfer() == Transfer.SIGMOID ? 0 : -1;
    for (int i = 0; i < Math.min(names.length, frame.outputs().length); i++) {
      rows.add(new Row(names[i], Words.number(frame.outputs()[i], 2), sensors + motors + i, min, 1, false));
    }
    return rows;
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    List<Row> rows = rows();
    if (rows.isEmpty()) {
      return;
    }
    double each = Math.min(110, (h - BOTTOM) / rows.size());
    for (int i = 0; i < rows.size(); i++) {
      row(g, rows.get(i), i * each, each - 8, w);
    }
    double y = rows.size() * each + BOTTOM / 2;
    String ago = frame.pole() != null ? Words.number(Traces.STEPS / Player.STEPS_PER_SECOND, 0) + " s" : Traces.STEPS + " steps";
    text(g, ago + " ago", LEFT, y, TextAlignment.LEFT, theme.now().soft(), 13);
    text(g, "now", w - 4, y, TextAlignment.RIGHT, theme.now().soft(), 13);
  }

  private void row(GraphicsContext g, Row row, double top, double height, double w) {
    Theme.Palette p = theme.now();
    int size = traces.copy(row.index(), values);
    // Speeds have no real limit, so they often leave the range of their sensor.
    double min = row.min();
    double max = row.max();
    for (int i = 0; i < size; i++) {
      values[i] = Float.isFinite(values[i]) ? values[i] : 0;
      min = Math.min(min, values[i]);
      max = Math.max(max, values[i]);
    }
    double middle = top + height / 2;
    double centre = (min + max) / 2;
    double scale = height / (max - min);
    double zero = middle + centre * scale;
    line(g, LEFT, zero, w - 4, zero, p.line(), 1);
    text(g, row.name(), 2, middle - 8, TextAlignment.LEFT, p.ink(), 14);
    text(g, row.value(), 2, middle + 8, TextAlignment.LEFT, p.soft(), 13);
    double perStep = (w - 4 - LEFT) / Traces.STEPS;
    double before = 0;
    g.setLineWidth(2);
    g.setStroke(p.ink());
    for (int i = 0; i < size; i++) {
      double value = values[i];
      double x = LEFT + (Traces.STEPS - size + i) * perStep;
      double y = middle - (value - centre) * scale;
      if (i == 0) {
        color(g, row, value);
        g.beginPath();
        g.moveTo(x, y);
      } else {
        g.lineTo(x, y);
        if (row.signed() && value < 0 != before < 0) {
          g.stroke();
          color(g, row, value);
          g.beginPath();
          g.moveTo(x, y);
        }
      }
      before = value;
    }
    if (size > 0) {
      g.stroke();
    }
  }

  private void color(GraphicsContext g, Row row, double value) {
    Color signed = value < 0 ? theme.now().negative() : theme.now().positive();
    g.setStroke(row.signed() ? signed : theme.now().ink());
  }
}
