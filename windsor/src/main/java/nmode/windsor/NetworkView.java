package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import java.util.function.Consumer;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

/** Draws a network. Line width is the size of a weight; the colour of a neuron is its output. */
final class NetworkView extends Drawing {
  /** A neuron or a synapse. */
  record Part(boolean neuron, int index) {}

  private final boolean small;
  /** Names closer together than this cannot be read. Then only the one under the mouse is shown. */
  private static final double NAMED = 14;

  private final Consumer<Part> onChoose;
  private Genome genome;
  private String[] names = {};
  private double[] outputs;
  private double[] weights;
  private double[] shares;
  private Part chosen;
  private Part hover;
  private NetworkLayout places;
  private boolean inputsNamed;
  private boolean outputsNamed;

  /** @param onChoose gets the part that was clicked, or null for a picture that cannot be clicked */
  NetworkView(Theme theme, double width, double height, boolean small, Consumer<Part> onChoose) {
    super(theme, width, height);
    this.small = small;
    this.onChoose = onChoose;
    if (onChoose == null) {
      return;
    }
    setOnMouseMoved(e -> hover(nearest(e.getX(), e.getY())));
    setOnMouseExited(e -> hover(null));
    setOnMouseClicked(e -> onChoose.accept(nearest(e.getX(), e.getY())));
  }

  private void hover(Part now) {
    setCursor(now != null ? Cursor.HAND : Cursor.DEFAULT);
    if (now == null ? hover != null : !now.equals(hover)) {
      hover = now;
      redraw();
    }
  }

  void show(Genome newGenome, String[] newNames) {
    genome = newGenome;
    names = newNames;
    redraw();
  }

  /** The present outputs of all neurons, and the weights if they are not those of the genome. */
  void showActivity(double[] newOutputs, double[] newWeights) {
    outputs = newOutputs;
    if (newWeights != null || weights != null) {
      weights = newWeights;
      redraw();
    } else {
      redrawAbove();
    }
  }

  /** Draws neurons with a larger share (0 to 1) larger and darker, instead of their output. */
  void showShares(double[] newShares) {
    shares = newShares;
    redraw();
  }

  void choose(Part part) {
    chosen = part;
    redraw();
  }

  private void place(double w, double h) {
    double before = 16;
    double after = 16;
    int inputs = genome.count(NeuronType.INPUT);
    int hidden = genome.count(NeuronType.HIDDEN);
    inputsNamed = h - 40 >= NAMED * inputs;
    outputsNamed = h - 40 >= NAMED * (genome.neurons().size() - inputs - hidden);
    if (!small) {
      for (int i = 0; i < names.length; i++) {
        double wide = width(names[i], 14) + 44;
        switch (genome.neurons().get(i).type()) {
          case INPUT -> before = inputsNamed ? Math.max(before, wide) : before;
          case OUTPUT, READ_BUFFER -> after = outputsNamed ? Math.max(after, wide) : after;
          case HIDDEN -> {}
        }
      }
    }
    if (shares == null) {
      places = NetworkLayout.of(genome, w, h, before, after, small ? 8 : 20, small ? 7 : 17);
      return;
    }
    places = NetworkLayout.of(genome, w, h, before + 8, after + 8, 28, 26);
    for (int i = 0; i < shares.length; i++) {
      places.radius()[i] *= 0.3 + 0.7 * shares[i];
    }
  }

  private double weight(int synapse) {
    SynapseGene s = genome.synapses().get(synapse);
    return weights != null && synapse < weights.length ? weights[synapse] : genome.weight(s);
  }

  /** A point on a synapse, t from 0 to 1: a slightly bent line, or a loop for a neuron that feeds itself. */
  private double[] point(SynapseGene s, double t) {
    double ax = places.x()[s.source()];
    double ay = places.y()[s.source()];
    double bx = places.x()[s.target()];
    double by = places.y()[s.target()];
    double r = places.radius()[s.source()];
    if (s.source() == s.target()) {
      double size = r * 0.75;
      double turn = Math.PI / 2 + 0.75 + (2 * Math.PI - 1.5) * t;
      return new double[] {ax + size * Math.cos(turn), ay - r - size * 0.75 + size * Math.sin(turn)};
    }
    double dx = bx - ax;
    double dy = by - ay;
    double length = Math.max(1, Math.hypot(dx, dy));
    double from = r / length;
    double to = 1 - (places.radius()[s.target()] + (small ? 2 : 4)) / length;
    double u = from + (to - from) * t;
    double bend = 0.1 * length * 4 * u * (1 - u);
    return new double[] {ax + dx * u - dy / length * bend, ay + dy * u + dx / length * bend};
  }

  private Part nearest(double x, double y) {
    if (genome == null || places == null) {
      return null;
    }
    for (int i = 0; i < places.x().length; i++) {
      if (Math.hypot(places.x()[i] - x, places.y()[i] - y) <= places.radius()[i] + 2) {
        return new Part(true, i);
      }
    }
    Part best = null;
    double distance = 9;
    for (int i = 0; i < genome.synapses().size(); i++) {
      for (double t = 0.05; t < 1; t += 0.03) {
        double[] p = point(genome.synapses().get(i), t);
        double d = Math.hypot(p[0] - x, p[1] - y);
        if (d < distance) {
          distance = d;
          best = new Part(false, i);
        }
      }
    }
    return best;
  }

  @Override
  void draw(GraphicsContext g, double w, double h) {
    if (genome == null) {
      return;
    }
    place(w, h);
    g.setLineCap(StrokeLineCap.ROUND);
    for (int i = 0; i < genome.synapses().size(); i++) {
      SynapseGene s = genome.synapses().get(i);
      var part = new Part(false, i);
      if (part.equals(chosen) || part.equals(hover)) {
        synapse(g, s, theme.now().select(), small ? 4 : 9, 0.35);
      }
      double weight = weight(i);
      Color color = weight < 0 ? theme.now().negative() : theme.now().positive();
      double width = (small ? 0.6 : 1) + Math.min(small ? 2.2 : 6, Math.abs(weight) * (small ? 0.5 : 1.1));
      synapse(g, s, color, width, 0.9);
      arrow(g, s, color, (small ? 3 : 5) + 1.3 * width);
    }
    if (genome.synapses().isEmpty() && !small) {
      text(g, "This network has no synapses", w / 2, h - 12, TextAlignment.CENTER, theme.now().soft(), 13);
    }
  }

  private void synapse(GraphicsContext g, SynapseGene s, Color color, double width, double opacity) {
    g.setStroke(color.deriveColor(0, 1, 1, opacity));
    g.setLineWidth(width);
    g.beginPath();
    double[] a = point(s, 0);
    double[] b = point(s, 1);
    g.moveTo(a[0], a[1]);
    // Ends inside the arrow head, whose tip is the end of the synapse.
    double end = s.source() == s.target() ? 0.9 : 1 - (2 + width) / Math.max(20, Math.hypot(b[0] - a[0], b[1] - a[1]));
    int parts = genome.synapses().size() > 500 ? 6 : 24;
    for (int i = 1; i <= parts; i++) {
      double[] p = point(s, end * i / parts);
      g.lineTo(p[0], p[1]);
    }
    g.stroke();
  }

  private void arrow(GraphicsContext g, SynapseGene s, Color color, double size) {
    double[] tip = point(s, 1);
    double[] back = point(s, 0.95);
    double angle = Math.atan2(tip[1] - back[1], tip[0] - back[0]);
    g.setFill(color);
    g.fillPolygon(
        new double[] {tip[0], tip[0] - size * Math.cos(angle - 0.45), tip[0] - size * Math.cos(angle + 0.45)},
        new double[] {tip[1], tip[1] - size * Math.sin(angle - 0.45), tip[1] - size * Math.sin(angle + 0.45)},
        3);
  }

  @Override
  void drawAbove(GraphicsContext g, double w, double h) {
    if (genome == null || places == null || places.x().length != genome.neurons().size()) {
      return;
    }
    for (int i = 0; i < genome.neurons().size(); i++) {
      neuron(g, i);
    }
    for (int i = 0; i < genome.neurons().size(); i++) {
      name(g, i);
    }
  }

  private void neuron(GraphicsContext g, int i) {
    double x = places.x()[i];
    double y = places.y()[i];
    double r = places.radius()[i];
    var part = new Part(true, i);
    boolean marked = part.equals(chosen) || part.equals(hover);
    double rim = marked ? 5 : Math.min(2, r / 3);
    g.setFill(marked ? theme.now().select().deriveColor(0, 1, 1, 0.5) : theme.now().panel());
    g.fillOval(x - r - rim, y - r - rim, 2 * (r + rim), 2 * (r + rim));
    g.setFill(shares != null ? theme.amount(shares[i]) : outputs == null || i >= outputs.length ? theme.now().line() : theme.signed(outputs[i]));
    g.fillOval(x - r, y - r, 2 * r, 2 * r);
    g.setStroke(theme.now().ink());
    g.setLineWidth(r < 8 ? 1 : 1.4);
    g.strokeOval(x - r, y - r, 2 * r, 2 * r);
  }

  /** Separate, because a name must be above all neurons. */
  private void name(GraphicsContext g, int i) {
    if (small || i >= names.length) {
      return;
    }
    double x = places.x()[i];
    double y = places.y()[i];
    double r = places.radius()[i];
    var part = new Part(true, i);
    boolean marked = part.equals(chosen) || part.equals(hover);
    NeuronType type = genome.neurons().get(i).type();
    boolean end = type != NeuronType.HIDDEN;
    if (end && marked && !(type == NeuronType.INPUT ? inputsNamed : outputsNamed)) {
      boolean left = type == NeuronType.INPUT;
      outlined(g, names[i], x + (left ? r + 9 : -r - 9), y, left ? TextAlignment.LEFT : TextAlignment.RIGHT);
    } else if (type == NeuronType.INPUT && inputsNamed) {
      text(g, names[i], x - r - 9, y, TextAlignment.RIGHT, theme.now().ink(), 14);
    } else if (type != NeuronType.HIDDEN && type != NeuronType.INPUT && outputsNamed) {
      text(g, names[i], x + r + 9, y, TextAlignment.LEFT, theme.now().ink(), 14);
    } else if (type == NeuronType.HIDDEN && (places.roomForNames() || marked)) {
      double below = y + r + 12;
      double at = below + 9 < getHeight() ? below : y - r - 12;
      outlined(g, names[i], x, at, TextAlignment.CENTER);
    }
  }

  /** An outline in the colour behind it keeps the name readable on top of synapses. */
  private void outlined(GraphicsContext g, String name, double x, double y, TextAlignment align) {
    g.setStroke(theme.now().panel());
    g.setLineWidth(5);
    g.setFont(Theme.font(13));
    g.setTextAlign(align);
    g.setTextBaseline(VPos.CENTER);
    g.strokeText(name, x, y);
    text(g, name, x, y, align, theme.now().ink(), 13);
  }
}
