package mockup;

import static mockup.Drawing.line;
import static mockup.Drawing.text;
import static mockup.Drawing.tip;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

/** The dynamics of a network: Brightwell's tools in one place. Plots follow the sliders. */
final class AnalyseView extends BorderPane {
  enum Tool {
    BIFURCATION("Bifurcation", "Which outputs occur in the long run when one parameter changes", TwoNeurons.CHAOS),
    BASINS("Basins of attraction", "Which behaviour each starting point leads to", TwoNeurons.THREE),
    RETURN("Return map", "Each output against the next one", TwoNeurons.CHAOS),
    TRANSIENTS("Transients", "How long each starting point takes to settle", TwoNeurons.THREE),
    CENTRALITY("Centrality", "How much of the signal flow passes each neuron", null);

    final String label;
    final String help;
    final TwoNeurons example;

    Tool(String label, String help, TwoNeurons example) {
      this.label = label;
      this.help = help;
      this.example = example;
    }
  }

  private static final String[] NAMES = {"Weight 1 to 1", "Weight 2 to 1", "Weight 1 to 2", "Weight 2 to 2", "Bias 1", "Bias 2"};
  private static final double LEFT = 58;
  private static final double BOTTOM = 40;
  private static final double RANGE = 16;

  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("analysis").factory());
  private final AtomicInteger request = new AtomicInteger();
  private final Session session;
  final SimpleObjectProperty<Tool> tool = new SimpleObjectProperty<>();
  private final SimpleObjectProperty<Integer> varied = new SimpleObjectProperty<>(4);
  private final Label title = Ui.label("", "title");
  private final Label help = Ui.label("", "soft");
  private final Label result = Ui.label("", "soft");
  private final VBox inspector = Ui.column(16, "inspector");
  private final NetworkView network = new NetworkView(600, 500, false);
  private TwoNeurons net = TwoNeurons.CHAOS;
  private Object data;
  private double mouseX = -1;
  private double mouseY = -1;

  private final Drawing plot = new Drawing(700, 560) {
    @Override
    void draw(GraphicsContext g, double w, double h) {
      drawPlot(g, w, h);
    }
  };

  AnalyseView(Session session) {
    this.session = session;
    var tools = Ui.column(4, "tools");
    var group = new ToggleGroup();
    for (Tool each : Tool.values()) {
      var button = new ToggleButton(each.label);
      button.setToggleGroup(group);
      button.setMaxWidth(Double.MAX_VALUE);
      button.setOnAction(e -> {
        button.setSelected(true);
        tool.set(each);
      });
      tool.addListener((o, a, b) -> button.setSelected(b == each));
      tools.getChildren().add(button);
    }
    var export = Ui.choice(new SimpleObjectProperty<String>(), s -> s, "SVG", "PNG", "CSV");
    export.getChildren().forEach(b -> ((ToggleButton) b).setOnAction(e -> {
      ((ToggleButton) b).setSelected(false);
      session.notInMockUp("Export");
    }));
    var head = Ui.row(10, new VBox(title, help), Ui.space(), Ui.label("Export", "soft"), export);
    var picture = new StackPane(plot, network);
    VBox.setVgrow(picture, Priority.ALWAYS);
    var stage = Ui.column(12, "stage", head, picture, result);
    var center = new BorderPane(stage);
    center.setLeft(tools);
    setCenter(center);
    var side = Ui.scroll(inspector, 300);
    side.getStyleClass().add("side");
    setRight(side);

    plot.setOnMouseMoved(e -> {
      mouseX = e.getX();
      mouseY = e.getY();
      plot.redraw();
    });
    plot.setOnMouseExited(e -> {
      mouseX = -1;
      plot.redraw();
    });
    tool.addListener((o, a, b) -> open());
    varied.addListener((o, a, b) -> open(net));
    session.selected.addListener((o, a, b) -> {
      if (tool.get() == Tool.CENTRALITY) {
        open();
      }
    });
    tool.set(Tool.BIFURCATION);
  }

  private void open() {
    open(tool.get().example);
  }

  private void open(TwoNeurons example) {
    title.setText(tool.get().label);
    help.setText(tool.get().help);
    data = null;
    boolean centrality = tool.get() == Tool.CENTRALITY;
    plot.setVisible(!centrality);
    network.setVisible(centrality);
    inspector.getChildren().clear();
    if (centrality) {
      showCentrality();
      return;
    }
    net = example;
    inspector.getChildren().addAll(
        Ui.label("Example network", "heading"),
        Ui.label("Two neurons that feed each other and themselves. Drag a slider and the plot follows.", "soft"));
    if (tool.get() == Tool.BIFURCATION) {
      inspector.getChildren().addAll(
          Ui.label("Along the x-axis", "group"), Ui.choice(varied, i -> NAMES[i], 4, 0, 1));
    }
    for (int i = 0; i < NAMES.length; i++) {
      if (tool.get() == Tool.BIFURCATION && i == varied.get()) {
        continue;
      }
      int k = i;
      double range = i < 4 ? 24 : 8;
      inspector.getChildren().add(new Ui.Dial(NAMES[i], "", -range, range, net.get(i), 1, v -> {
        net = net.with(k, v);
        calculate();
      }));
    }
    inspector.getChildren().add(Ui.button("Back to the example", "link", this::open));
    calculate();
  }

  /** Only the newest request counts: while a slider moves, older ones are dropped. */
  private void calculate() {
    int mine = request.incrementAndGet();
    TwoNeurons now = net;
    int parameter = varied.get();
    Supplier<Object> work =
        switch (tool.get()) {
          case BIFURCATION -> () -> now.bifurcation(parameter, lower(parameter), -lower(parameter), 1100, 640);
          case BASINS, TRANSIENTS -> () -> now.basins(RANGE, 260);
          default -> () -> now.orbit(500, 6000);
        };
    worker.execute(() -> {
      if (request.get() != mine) {
        return;
      }
      Object answer = work.get();
      Platform.runLater(() -> {
        if (request.get() == mine) {
          data = answer;
          describe();
          plot.redraw();
        }
      });
    });
  }

  private static double lower(int parameter) {
    return parameter < 4 ? -24 : -8;
  }

  private void describe() {
    if (data instanceof TwoNeurons.Basins b) {
      if (tool.get() == Tool.BASINS) {
        result.setText(
            b.count() == 1 ? "All starting points lead to the same behaviour."
                : b.count() <= 3 ? b.count() + " different behaviours, one colour each."
                : "The three most frequent behaviours have a colour, the rest is grey.");
      } else {
        int[] all = Arrays.stream(b.steps()).flatMapToInt(Arrays::stream).sorted().toArray();
        int middle = all[all.length / 2];
        result.setText(middle >= 390
            ? "Most starting points do not settle within 400 steps: chaotic, or a long cycle."
            : "Half of the starting points settle within " + middle + " steps. Darker takes longer.");
      }
    } else {
      result.setText(tool.get() == Tool.BIFURCATION
          ? "A single line is a steady output, several lines are a cycle, a cloud is chaos."
          : "A few points are a cycle, a curve with folds is chaos.");
    }
  }

  private void drawPlot(GraphicsContext g, double w, double h) {
    if (data == null) {
      text(g, "Calculating", w / 2, h / 2, TextAlignment.CENTER, Theme.now().soft(), 14);
      return;
    }
    switch (data) {
      case int[][] cells -> drawBifurcation(g, w, h, cells);
      case TwoNeurons.Basins basins -> drawBasins(g, w, h, basins);
      case double[] orbit -> drawReturnMap(g, w, h, orbit);
      default -> {}
    }
  }

  private void axes(GraphicsContext g, double x, double y, double w, double h, double x0, double x1, double y0,
      double y1, String nameX, String nameY) {
    var p = Theme.now();
    for (int i = 0; i <= 4; i++) {
      double u = i / 4.0;
      line(g, x + u * w, y + h, x + u * w, y + h + 5, p.faint(), 1);
      line(g, x - 5, y + h - u * h, x, y + h - u * h, p.faint(), 1);
      text(g, Ui.number(x0 + u * (x1 - x0), x1 - x0 < 3 ? 2 : 0), x + u * w, y + h + 16, TextAlignment.CENTER, p.soft(), 13);
      text(g, Ui.number(y0 + u * (y1 - y0), y1 - y0 < 3 ? 2 : 0), x - 10, y + h - u * h, TextAlignment.RIGHT, p.soft(), 13);
    }
    text(g, nameX, x + w / 2, y + h + 33, TextAlignment.CENTER, p.ink(), 14);
    g.save();
    g.translate(12, y + h / 2);
    g.rotate(-90);
    text(g, nameY, 0, 0, TextAlignment.CENTER, p.ink(), 14);
    g.restore();
    g.setStroke(p.line());
    g.setLineWidth(1);
    g.strokeRect(x, y, w, h);
  }

  private void drawBifurcation(GraphicsContext g, double w, double h, int[][] cells) {
    int columns = cells.length;
    int rows = cells[0].length;
    var image = new WritableImage(columns, rows);
    var pixels = image.getPixelWriter();
    Color ink = Theme.now().ink();
    for (int c = 0; c < columns; c++) {
      for (int r = 0; r < rows; r++) {
        int n = cells[c][r];
        if (n > 0) {
          pixels.setColor(c, r, ink.deriveColor(0, 1, 1, Math.min(1, 0.2 + 0.25 * Math.sqrt(n))));
        }
      }
    }
    double pw = w - LEFT - 10;
    double ph = h - BOTTOM - 14;
    g.drawImage(image, LEFT, 8, pw, ph);
    double low = lower(varied.get());
    axes(g, LEFT, 8, pw, ph, low, -low, 0, 1, NAMES[varied.get()], "Output of neuron 1");
    if (mouseX > LEFT && mouseX < LEFT + pw) {
      double value = low - 2 * low * (mouseX - LEFT) / pw;
      int[] column = cells[(int) ((mouseX - LEFT) / pw * (columns - 1))];
      long bands = IntStream.range(1, rows).filter(r -> column[r] > 0 && column[r - 1] == 0).count();
      line(g, mouseX, 8, mouseX, 8 + ph, Theme.now().select(), 1.5);
      tip(g, mouseX, mouseY, w, h, NAMES[varied.get()] + " " + Ui.number(value, 2),
          bands <= 1 ? "Steady output" : bands <= 16 ? bands + " separate values" : "Many values, probably chaos");
    }
  }

  private void drawBasins(GraphicsContext g, double w, double h, TwoNeurons.Basins basins) {
    int size = basins.attractor().length;
    int[] count = new int[basins.count()];
    int longest = 1;
    for (int[] row : basins.attractor()) {
      for (int a : row) {
        count[a]++;
      }
    }
    for (int[] row : basins.steps()) {
      for (int s : row) {
        longest = Math.max(longest, s);
      }
    }
    Integer[] order = IntStream.range(0, count.length).boxed().sorted((a, b) -> count[b] - count[a]).toArray(Integer[]::new);
    int[] rank = new int[count.length];
    for (int i = 0; i < order.length; i++) {
      rank[order[i]] = i;
    }
    var image = new WritableImage(size, size);
    var pixels = image.getPixelWriter();
    Color[] groups = Theme.now().groups();
    for (int r = 0; r < size; r++) {
      for (int c = 0; c < size; c++) {
        int k = rank[basins.attractor()[r][c]];
        Color color = tool.get() == Tool.BASINS
            ? k < groups.length ? groups[k] : Theme.now().faint()
            : Theme.now().panel().interpolate(Theme.now().select(),
                Math.min(1, 0.06 + 0.94 * Math.log(1 + basins.steps()[r][c]) / Math.log(1 + longest)));
        pixels.setColor(c, r, color);
      }
    }
    double side = Math.min(w - LEFT - 10, h - BOTTOM - 14);
    double left = LEFT + (w - LEFT - 10 - side) / 2;
    g.setImageSmoothing(false);
    g.drawImage(image, left, 8, side, side);
    axes(g, left, 8, side, side, -RANGE, RANGE, -RANGE, RANGE, "Start of neuron 1", "Start of neuron 2");
    int col = (int) ((mouseX - left) / side * size);
    int row = (int) ((mouseY - 8) / side * size);
    if (mouseX > left && col < size && mouseY > 8 && row < size) {
      int k = rank[basins.attractor()[row][col]];
      int s = basins.steps()[row][col];
      tip(g, mouseX, mouseY, w, h,
          "Start " + Ui.number(RANGE * (2.0 * col / size - 1), 1) + ", " + Ui.number(RANGE * (1 - 2.0 * row / size), 1),
          "Behaviour " + (k + 1) + ", reached by " + Math.round(100.0 * count[order[k]] / size / size) + "%",
          s >= 390 ? "Does not settle" : "Settles after " + s + " steps");
    }
  }

  private void drawReturnMap(GraphicsContext g, double w, double h, double[] orbit) {
    double side = Math.min(w - LEFT - 10, h - BOTTOM - 14);
    double left = LEFT + (w - LEFT - 10 - side) / 2;
    line(g, left, 8 + side, left + side, 8, Theme.now().line(), 1);
    g.setFill(Theme.now().ink().deriveColor(0, 1, 1, 0.55));
    for (int i = 1; i < orbit.length; i++) {
      g.fillOval(left + orbit[i - 1] * side - 1.4, 8 + (1 - orbit[i]) * side - 1.4, 2.8, 2.8);
    }
    axes(g, left, 8, side, side, 0, 1, 0, 1, "Output of neuron 1", "Output one step later");
  }

  /** Stand-in measure: weights in plus weights out, relative to the largest. */
  private void showCentrality() {
    Evolution.Individual individual = session.selected.get();
    Genome genome = individual.genome();
    double[] flow = new double[genome.neurons()];
    for (Genome.Synapse s : genome.synapses()) {
      flow[s.from()] += Math.abs(s.weight());
      flow[s.to()] += Math.abs(s.weight());
    }
    double max = Math.max(1e-9, Arrays.stream(flow).max().orElse(1));
    double[] size = Arrays.stream(flow).map(f -> f / max).toArray();
    network.show(genome);
    network.showSizes(size);
    result.setText("Larger neurons carry more. The mock-up simply adds up the weights at each neuron.");
    inspector.getChildren().addAll(
        Ui.label("Individual " + individual.id(), "heading"),
        Ui.label("The network you selected in " + session.run.get().name + ".", "soft"));
    IntStream.range(0, size.length).boxed().sorted((a, b) -> Double.compare(size[b], size[a])).forEach(i ->
        inspector.getChildren().add(Ui.row(8, Ui.label(genome.name(i), "dial-name"), Ui.space(),
            Ui.label(Ui.number(100 * size[i], 0) + "%", "dial-value"))));
  }
}
