package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import nmode.donnington.Environment;
import nmode.donnington.Parameter;
import nmode.donnington.Spec;
import nmode.donnington.Step;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import nmode.wallingford.EvolutionSettings;
import nmode.wallingford.NetworkPlan;
import nmode.wallingford.RunConfig;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.function.BooleanSupplier;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.stage.Stage;
import javafx.util.Duration;
import javax.imageio.ImageIO;

/**
 * Makes a short real evolution and writes pictures of every part of the window, light and dark, large and small. So
 * the look can be checked without clicking.
 */
final class Pictures {
  private static final double SMALL_WIDTH = 1100;
  private static final double SMALL_HEIGHT = 700;

  /** Something to do, and when it is ready for the next one. */
  private record Act(String name, Runnable action, BooleanSupplier ready, double seconds) {}

  /** A pole that nobody can recognise as one, to show how a task without a drawing looks. */
  private record Plain(Environment inside) implements Environment {
    @Override
    public Spec spec() {
      return inside.spec();
    }

    @Override
    public double[] reset(long seed) {
      return inside.reset(seed);
    }

    @Override
    public Step step(double[] motors) {
      return inside.step(motors);
    }
  }

  private record PlainTask(Task inside) implements Task {
    @Override
    public String name() {
      return "plain";
    }

    @Override
    public String description() {
      return inside.description();
    }

    @Override
    public List<Parameter> parameters() {
      return inside.parameters();
    }

    @Override
    public Environment create(Values values) {
      return new Plain(inside.create(values));
    }
  }

  private final Stage stage;
  private final Session session;
  private final Theme theme;
  private final EvolveView evolve;
  private final RunView run;
  private final AnalyseView analyse;
  private final Path folder;
  private final Queue<Act> acts = new ArrayDeque<>();
  private int number;

  Pictures(
      Stage stage, Session session, Theme theme, EvolveView evolve, RunView run, AnalyseView analyse, Path folder) {
    this.stage = stage;
    this.session = session;
    this.theme = theme;
    this.evolve = evolve;
    this.run = run;
    this.analyse = analyse;
    this.folder = folder;
  }

  void start() {
    try {
      Files.createDirectories(folder);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    picture("new", () -> {}, 0.5, true);
    picture("new-wrong", () -> type(evolve, "0.55", "strong"), 0.3, false);
    evolution("1", 80);
    picture("evolve", () -> session.follow.set(true), 0.5, true);
    act("", () -> session.pick(someone(40)), 0.8);
    picture("evolve-synapses", () -> choose("Synapses"), 0.5, false);
    act("", () -> session.follow.set(true), 0.8);
    picture("run", () -> session.openPick(Session.Mode.RUN), 3.5, true);
    picture("run-weight", () -> run.choose(new NetworkView.Part(false, 0)), 0.5, true);
    picture(
        "run-neuron",
        () -> {
          run.choose(new NetworkView.Part(true, session.edits().now().neurons().size() - 1));
          choose("Outputs of neurons");
        },
        0.5, false);
    picture("run-plain", this::plain, 2, false);
    act("", () -> choose("Sensors and motors"), 0.1);
    act("", () -> session.openPick(Session.Mode.ANALYSE), 0.3);
    for (Tool tool : List.of(Tool.TRANSIENTS, Tool.BIFURCATION, Tool.PERIODS)) {
      analysis("pole", tool, false);
    }
    act("", () -> analyse("Two neurons", "The chaotic network by F. Pasemann", chaos()), 0.3);
    for (Tool tool : Tool.values()) {
      analysis("chaos", tool, tool == Tool.BIFURCATION || tool == Tool.PERIODS);
    }
    act("", () -> analyse("12 neurons", "Random, with 43 synapses", twelve()), 0.3);
    for (Tool tool : Tool.values()) {
      analysis("twelve", tool, tool == Tool.BASINS || tool == Tool.TRANSIENTS);
    }
    act("", () -> session.mode.set(Session.Mode.EVOLVE), 0.1);
    evolution("3", 25);
    picture("run-3-segments", () -> session.openPick(Session.Mode.RUN), 1.0, false);
    next();
  }

  private void act(String name, Runnable action, double seconds) {
    acts.add(new Act(name, action, () -> true, seconds));
  }

  private void evolution(String segments, int generations) {
    Task pole = Tasks.named("pole");
    var config =
        new RunConfig(
            3, pole, new Values(pole.parameters(), Map.of("segments", segments)), NetworkPlan.STANDARD,
            EvolutionSettings.of(
                Map.of("neuronCost", "0.3", "synapseCost", "0.1", "lostSynapse", "0.2", "newNeuron", "0.05")));
    acts.add(
        new Act(
            "",
            () -> session.create(folder.resolve("runs/run-" + segments), config, generations, System.err::println),
            () ->
                session.run() != null && session.run().state() == RunController.State.PAUSED
                    && session.run().history().generations() == generations,
            0.5));
  }

  /** The best of an early generation. */
  private nmode.wallingford.RunFolder.Entry someone(int generation) {
    return session.run().history().slices().get(generation - 1).everyone().getFirst();
  }

  private void analysis(String network, Tool tool, boolean small) {
    acts.add(
        new Act(
            "",
            () -> session.analysis.tool.set(tool),
            () -> session.analysis.outcome.get() != null && !session.analysis.calculator().busy().get(),
            0.4));
    picture("analyse-" + network + "-" + tool.label.toLowerCase(Locale.ROOT).replace(' ', '-'), () -> {}, 0.1, small);
  }

  private void analyse(String name, String origin, Genome genome) {
    Subject now = session.subject.get();
    session.show(new Subject(name, origin, genome, now.task(), now.settings(), true, 1, "1"));
  }

  private static Genome chaos() {
    return Genome.of(
        Transfer.SIGMOID,
        List.of(NeuronGene.of(NeuronType.OUTPUT).withBias(-2.6), NeuronGene.of(NeuronType.OUTPUT).withBias(3)),
        List.of(SynapseGene.of(0, 0, -20), SynapseGene.of(1, 0, 6), SynapseGene.of(0, 1, -6)));
  }

  private static Genome twelve() {
    var random = new Random(2);
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < 12; i++) {
      NeuronType type = i < 4 ? NeuronType.INPUT : i == 4 ? NeuronType.OUTPUT : NeuronType.HIDDEN;
      neurons.add(NeuronGene.of(type).withBias(type == NeuronType.INPUT ? 0 : random.nextGaussian()));
    }
    var synapses = new ArrayList<SynapseGene>();
    for (int i = 0; i < 43; i++) {
      synapses.add(SynapseGene.of(random.nextInt(12), 4 + random.nextInt(8), 2.5 * random.nextGaussian()));
    }
    return Genome.of(Transfer.TANH, neurons, synapses);
  }

  private void plain() {
    Subject now = session.subject.get();
    Genome genome = now.genome();
    session.show(
        new Subject(
            "Without a drawing", "Sensors and motors as bars", genome, new PlainTask(now.task()), now.settings(),
            true, 5, "5"));
  }

  private void picture(String name, Runnable prepare, double seconds, boolean small) {
    act("", prepare, seconds);
    act(name + "-light", () -> theme.dark.set(false), 0.2);
    act(name + "-dark", () -> theme.dark.set(true), 0.2);
    if (small) {
      act("", () -> size(SMALL_WIDTH, SMALL_HEIGHT), 0.3);
      act(name + "-small-dark", () -> {}, 0.1);
      act(name + "-small-light", () -> theme.dark.set(false), 0.2);
      double w = stage.getWidth();
      double h = stage.getHeight();
      act("", () -> size(w, h), 0.3);
    }
  }

  private void size(double w, double h) {
    stage.setWidth(w);
    stage.setHeight(h);
  }

  private static void type(EvolveView in, String before, String text) {
    in.lookupAll(".text-field").stream()
        .map(TextField.class::cast)
        .filter(f -> f.getText().equals(before) && f.getParent().getParent().isVisible())
        .forEach(f -> f.setText(text));
  }

  private void choose(String button) {
    stage.getScene().getRoot().lookupAll(".choice .toggle-button").stream()
        .map(javafx.scene.control.ToggleButton.class::cast)
        .filter(b -> b.getText().equals(button))
        .forEach(javafx.scene.control.ToggleButton::fire);
  }

  private void next() {
    Act act = acts.poll();
    if (act == null) {
      Platform.exit();
      return;
    }
    act.action().run();
    wait(act);
  }

  private void wait(Act act) {
    var pause = new PauseTransition(Duration.seconds(act.seconds()));
    pause.setOnFinished(
        e -> {
          if (!act.ready().getAsBoolean()) {
            wait(act);
            return;
          }
          if (!act.name().isEmpty()) {
            save("%02d-%s.png".formatted(++number, act.name()));
          }
          next();
        });
    pause.play();
  }

  private void save(String name) {
    try {
      ImageIO.write(copy(stage.getScene().snapshot(null)), "png", folder.resolve(name).toFile());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static BufferedImage copy(Image image) {
    int w = (int) image.getWidth();
    int h = (int) image.getHeight();
    int[] pixels = new int[w * h];
    image.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
    var copy = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    copy.setRGB(0, 0, w, h, pixels, 0, w);
    return copy;
  }
}
