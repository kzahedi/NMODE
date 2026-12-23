package mockup;

import java.util.function.IntConsumer;
import java.util.function.Supplier;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

/** Draws a network: inputs left, output right, hidden neurons between. Line width is the size of a weight. */
final class NetworkView extends Drawing {
  private final boolean small;
  private Genome genome = Genome.empty(4);
  private Supplier<double[]> activity = () -> null;
  private double[] size;
  private int chosen = -1;
  private int hover = -1;
  private IntConsumer onChoose;

  NetworkView(double width, double height, boolean small) {
    super(width, height);
    this.small = small;
    setOnMouseMoved(e -> {
      int now = onChoose == null ? -1 : nearest(e.getX(), e.getY());
      setCursor(now >= 0 ? Cursor.HAND : Cursor.DEFAULT);
      if (now != hover) {
        hover = now;
        redraw();
      }
    });
    setOnMouseExited(e -> {
      hover = -1;
      redraw();
    });
    setOnMouseClicked(e -> {
      if (onChoose != null && nearest(e.getX(), e.getY()) >= 0) {
        choose(nearest(e.getX(), e.getY()));
      }
    });
  }

  void show(Genome genome) {
    this.genome = genome;
    if (chosen >= genome.synapses().size()) {
      chosen = -1;
    }
    redraw();
  }

  void showActivity(Supplier<double[]> activity) {
    this.activity = activity;
  }

  /** Relative size of each neuron, 0 to 1. */
  void showSizes(double[] size) {
    this.size = size;
    redraw();
  }

  void onChoose(IntConsumer action) {
    onChoose = action;
  }

  void choose(int synapse) {
    chosen = synapse;
    if (onChoose != null) {
      onChoose.accept(synapse);
    }
    redraw();
  }

  private double radius(int neuron) {
    double base = small ? 7 : 17;
    return size == null ? base : base * (0.45 + 1.1 * size[neuron]);
  }

  private double[] place(int neuron) {
    double w = getWidth();
    double h = getHeight();
    double left = small ? 16 : 118;
    double right = small ? 16 : 92;
    double pad = small ? 12 : 34;
    if (neuron < genome.inputs()) {
      return new double[] {left, pad + (h - 2 * pad) * (neuron + 0.5) / genome.inputs()};
    }
    if (neuron == genome.output()) {
      return new double[] {w - right, h / 2};
    }
    int k = neuron - genome.output() - 1;
    int n = genome.hidden();
    double x = left + (w - left - right) * (k % 2 == 0 ? 0.42 : 0.64);
    return new double[] {x, pad + (h - 2 * pad) * (k + 0.5) / n};
  }

  /** Points on a synapse: a slightly bent line, or a loop for a neuron that feeds itself. */
  private double[] point(Genome.Synapse s, double t) {
    double[] a = place(s.from());
    double[] b = place(s.to());
    if (s.from() == s.to()) {
      double r = radius(s.from());
      double size = r * 0.75;
      double turn = Math.PI / 2 + 0.75 + (2 * Math.PI - 1.5) * t;
      return new double[] {a[0] + size * Math.cos(turn), a[1] - r - size * 0.75 + size * Math.sin(turn)};
    }
    double dx = b[0] - a[0];
    double dy = b[1] - a[1];
    double length = Math.max(1, Math.hypot(dx, dy));
    double from = radius(s.from()) / length;
    double to = 1 - (radius(s.to()) + (small ? 2 : 4)) / length;
    double u = from + (to - from) * t;
    double bend = 0.1 * length * 4 * u * (1 - u);
    return new double[] {a[0] + dx * u - dy / length * bend, a[1] + dy * u + dx / length * bend};
  }

  private int nearest(double x, double y) {
    int best = -1;
    double distance = 9;
    for (int i = 0; i < genome.synapses().size(); i++) {
      for (double t = 0.05; t < 1; t += 0.03) {
        double[] p = point(genome.synapses().get(i), t);
        double d = Math.hypot(p[0] - x, p[1] - y);
        if (d < distance) {
          distance = d;
          best = i;
        }
      }
    }
    return best;
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    double[] now = activity.get();
    g.setLineCap(StrokeLineCap.ROUND);
    for (int i = 0; i < genome.synapses().size(); i++) {
      if (i == chosen || i == hover) {
        synapse(g, genome.synapses().get(i), Theme.now().select(), small ? 4 : 9, 0.35);
      }
      Genome.Synapse s = genome.synapses().get(i);
      Color color = s.weight() < 0 ? Theme.now().negative() : Theme.now().positive();
      double width = (small ? 0.6 : 1) + Math.min(small ? 2.2 : 6, Math.abs(s.weight()) * (small ? 0.5 : 1.1));
      double head = (small ? 3 : 5) + 1.3 * width;
      synapse(g, s, color, width, 0.9);
      arrow(g, s, color, head);
    }
    for (int i = 0; i < genome.neurons(); i++) {
      neuron(g, i, now);
    }
    if (genome.synapses().isEmpty() && !small) {
      text(g, "This network has no synapses", w / 2, h - 16, TextAlignment.CENTER, Theme.now().soft(), 13);
    }
  }

  private void synapse(GraphicsContext g, Genome.Synapse s, Color color, double width, double opacity) {
    g.setStroke(color.deriveColor(0, 1, 1, opacity));
    g.setLineWidth(width);
    g.beginPath();
    double[] p = point(s, 0);
    g.moveTo(p[0], p[1]);
    // Ends inside the arrow head, whose tip is the end of the synapse.
    double[] a = point(s, 0);
    double[] b = point(s, 1);
    double end = s.from() == s.to() ? 0.9 : 1 - (2 + width) / Math.max(20, Math.hypot(b[0] - a[0], b[1] - a[1]));
    for (int i = 1; i <= 30; i++) {
      p = point(s, end * i / 30);
      g.lineTo(p[0], p[1]);
    }
    g.stroke();
  }

  private void arrow(GraphicsContext g, Genome.Synapse s, Color color, double size) {
    double[] tip = point(s, 1);
    double[] back = point(s, 0.95);
    double angle = Math.atan2(tip[1] - back[1], tip[0] - back[0]);
    g.setFill(color);
    g.fillPolygon(
        new double[] {tip[0], tip[0] - size * Math.cos(angle - 0.45), tip[0] - size * Math.cos(angle + 0.45)},
        new double[] {tip[1], tip[1] - size * Math.sin(angle - 0.45), tip[1] - size * Math.sin(angle + 0.45)},
        3);
  }

  private void neuron(GraphicsContext g, int i, double[] now) {
    double[] p = place(i);
    double r = radius(i);
    g.setFill(Theme.now().panel());
    g.fillOval(p[0] - r - 2, p[1] - r - 2, 2 * r + 4, 2 * r + 4);
    g.setFill(now == null || i >= now.length ? Theme.now().line() : Theme.signed(now[i]));
    g.fillOval(p[0] - r, p[1] - r, 2 * r, 2 * r);
    g.setStroke(Theme.now().ink());
    g.setLineWidth(small ? 1 : 1.4);
    g.strokeOval(p[0] - r, p[1] - r, 2 * r, 2 * r);
    if (small) {
      return;
    }
    if (i < genome.inputs()) {
      text(g, genome.name(i), p[0] - r - 9, p[1], TextAlignment.RIGHT, Theme.now().ink(), 14);
    } else if (i == genome.output()) {
      text(g, genome.name(i), p[0] + r + 9, p[1], TextAlignment.LEFT, Theme.now().ink(), 14);
    } else {
      // An outline in the colour behind it keeps the name readable on top of synapses.
      g.setStroke(size == null ? Theme.now().panel() : Theme.now().ground());
      g.setLineWidth(5);
      g.setFont(Theme.font(13));
      g.setTextAlign(TextAlignment.CENTER);
      g.setTextBaseline(VPos.CENTER);
      g.strokeText(genome.name(i), p[0], p[1] + r + 12);
      text(g, genome.name(i), p[0], p[1] + r + 12, TextAlignment.CENTER, Theme.now().ink(), 13);
    }
  }
}
