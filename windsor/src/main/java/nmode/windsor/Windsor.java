package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.donnington.Experiments;
import nmode.wallingford.WindowSocket;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

/**
 * The window of NMODE.
 *
 * <ul>
 *   <li>{@code --runs=<folder>}: where new runs are written, normally NMODE in the home folder
 *   <li>{@code --experiments=<folder>}: where your own experiments are, normally NMODE/experiments in the home folder
 *   <li>{@code --threads=<n>}: for the evolution, normally one less than there are cores
 *   <li>{@code --pictures=<folder>}: writes pictures of a short real evolution and ends, without a visible window
 * </ul>
 */
public final class Windsor extends Application {
  private final BorderPane root = new BorderPane();
  private final Theme theme = new Theme();
  private final Map<Session.Mode, Node> views = new EnumMap<>(Session.Mode.class);
  private Session session;
  /** Null if it could not be opened. */
  private Door door;
  private EvolveView evolve;
  private RunView run;
  private AnalyseView analyse;

  public static void main(String[] args) {
    launch(args);
  }

  @Override
  public void start(Stage stage) {
    Theme.loadFonts();
    Map<String, String> options = getParameters().getNamed();
    String pictures = options.get("pictures");
    // Pictures come from a run of their own.
    String runs = pictures == null ? options.get("runs") : pictures + "/runs";
    String own = options.get("experiments");
    var experiments = new Experiments(own == null ? Experiments.usualFolder() : Path.of(own).toAbsolutePath());
    session =
        new Session(
            runs == null ? Path.of(System.getProperty("user.home"), "NMODE") : Path.of(runs).toAbsolutePath(),
            threads(options.get("threads")), experiments::named, Platform::runLater);
    session.experiments = experiments;
    Thread.setDefaultUncaughtExceptionHandler((thread, e) -> unexpected(e));
    evolve = new EvolveView(session, theme);
    run = new RunView(session, theme);
    views.put(Session.Mode.EVOLVE, evolve);
    views.put(Session.Mode.RUN, run);
    analyse = new AnalyseView(session, theme);
    views.put(Session.Mode.ANALYSE, analyse);

    root.setTop(top());
    root.setLeft(sidebar());
    root.setCenter(new StackPane(views.values().toArray(Node[]::new)));
    root.getStyleClass().add("window");
    Runnable show = () -> views.forEach((mode, view) -> view.setVisible(session.mode.get() == mode));
    session.mode.addListener((o, a, b) -> show.run());
    show.run();
    root.setStyle(theme.css());
    theme.dark.addListener((o, a, b) -> root.setStyle(theme.css()));

    var screen = Screen.getPrimary().getVisualBounds();
    var scene = new Scene(root, Math.min(1700, screen.getWidth() - 60), Math.min(1040, screen.getHeight() - 60));
    scene.getStylesheets().add(Windsor.class.getResource("style.css").toExternalForm());
    keys(scene);
    stage.setTitle("NMODE");
    stage.setMinWidth(1100);
    stage.setMinHeight(700);
    stage.setScene(scene);
    if (pictures != null) {
      stage.setOpacity(0);
      stage.show();
      new Pictures(stage, session, theme, evolve, run, analyse, Path.of(pictures)).start();
      return;
    }
    stage.show();
    session.findRuns();
    every(2, session::look);
    var commands = new Commands(session, () -> Pictures.copy(scene.snapshot(null)));
    try {
      door =
          new Door(
              WindowSocket.path(),
              (what, with) ->
                  CompletableFuture.supplyAsync(() -> commands.obey(what, with), Platform::runLater)
                      .thenCompose(answer -> answer));
    } catch (IOException | RuntimeException e) {
      session.say(Words.problem(e));
    }
  }

  private static void every(double seconds, Runnable action) {
    var clock = new Timeline(new KeyFrame(Duration.seconds(seconds), e -> action.run()));
    clock.setCycleCount(Animation.INDEFINITE);
    clock.play();
  }

  private static int threads(String wanted) {
    if (wanted != null && wanted.matches("[1-9]\\d{0,3}")) {
      return Integer.parseInt(wanted);
    }
    return Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
  }

  /** Called after the window has closed, however that happened. Waits for the last files of the evolutions. */
  @Override
  public void stop() {
    if (door != null) {
      door.close();
    }
    if (session != null) {
      session.close();
    }
  }

  /** A mistake in the program should not take a running evolution with it. */
  private void unexpected(Throwable e) {
    e.printStackTrace();
    Platform.runLater(() -> session.say(Words.problem(e)));
  }

  private void keys(Scene scene) {
    KeyCode[] digits = {KeyCode.DIGIT1, KeyCode.DIGIT2, KeyCode.DIGIT3};
    for (Session.Mode mode : views.keySet()) {
      scene.getAccelerators().put(
          new KeyCodeCombination(digits[mode.ordinal()], KeyCombination.SHORTCUT_DOWN), () -> session.mode.set(mode));
    }
    scene.addEventFilter(
        KeyEvent.KEY_PRESSED,
        e -> {
          if (e.getTarget() instanceof TextInputControl) {
            return;
          }
          if (e.getCode() == KeyCode.SPACE) {
            if (session.mode.get() == Session.Mode.EVOLVE) {
              evolve.toggle();
            } else if (session.mode.get() == Session.Mode.RUN) {
              run.toggle();
            }
            e.consume();
          } else if (e.getCode() == KeyCode.Z && e.isShortcutDown() && session.mode.get() == Session.Mode.RUN) {
            run.undo();
            e.consume();
          }
        });
  }

  private Node top() {
    var modes = Ui.choice(session.mode, m -> m.label, new ArrayList<>(views.keySet()));
    modes.getStyleClass().add("modes");
    var dark = new ToggleButton("Dark");
    dark.getStyleClass().add("plain");
    dark.selectedProperty().bindBidirectional(theme.dark);
    var message = Ui.label("", "soft");
    message.textProperty().bind(session.message);
    var hide = new PauseTransition(Duration.seconds(8));
    hide.setOnFinished(e -> session.message.set(""));
    session.message.addListener((o, a, b) -> hide.playFromStart());
    var bar = Ui.row(16, Ui.label("NMODE", "name"), modes, Ui.space(), message, dark);
    dark.setMinWidth(StackPane.USE_PREF_SIZE);
    bar.getStyleClass().add("top");
    return bar;
  }

  private Node sidebar() {
    var list = Ui.column(2, "runs");
    var scroll = Ui.scroll(list);
    VBox.setVgrow(scroll, javafx.scene.layout.Priority.ALWAYS);
    var buttons = new LinkedHashMap<RunItem, ToggleButton>();
    Runnable refresh =
        () ->
            buttons.forEach(
                (item, button) -> {
                  button.setSelected(session.item.get() == item && !session.setup.get());
                  boolean running = item.run != null && (item.run.state().busy() || item.run.elsewhere());
                  boolean failed = item.run != null && item.run.state() == RunController.State.FAILED;
                  button.setText(
                      item.name + (running ? ", running" : failed ? ", problem" : ", generation " + item.generation()));
                });
    Runnable build =
        () -> {
          buttons.clear();
          list.getChildren().setAll(Ui.label("Experiments", "heading"));
          var groups = new LinkedHashMap<String, List<RunItem>>();
          session.items.forEach(i -> groups.computeIfAbsent(i.group, g -> new ArrayList<>()).add(i));
          groups.forEach(
              (group, items) -> {
                list.getChildren().add(Ui.label(group, "group"));
                for (RunItem item : items) {
                  var button = new ToggleButton();
                  button.setMnemonicParsing(false);
                  button.setMaxWidth(Double.MAX_VALUE);
                  button.setOnAction(
                      e -> {
                        session.select(item);
                        refresh.run();
                      });
                  buttons.put(item, button);
                  list.getChildren().add(button);
                }
              });
          if (groups.isEmpty()) {
            list.getChildren().add(Ui.label("None yet", "help"));
          }
          list.getChildren().addAll(
              Ui.button("New experiment", "link", this::newExperiment), Ui.button("Open a run", "link", this::openRun));
          refresh.run();
        };
    session.items.addListener((javafx.beans.InvalidationListener) o -> build.run());
    session.news.addListener((o, a, b) -> refresh.run());
    session.item.addListener((o, a, b) -> refresh.run());
    session.setup.addListener((o, a, b) -> refresh.run());
    build.run();
    var side = new VBox(scroll, card());
    side.getStyleClass().add("sidebar");
    side.setMinWidth(232);
    side.setPrefWidth(248);
    return side;
  }

  private void newExperiment() {
    session.mode.set(Session.Mode.EVOLVE);
    session.setup.set(true);
  }

  private void openRun() {
    File folder = new DirectoryChooser().showDialog(root.getScene().getWindow());
    if (folder != null) {
      session.openRun(folder.toPath());
    }
  }

  /** The selected individual. */
  private Node card() {
    var picture = new NetworkView(theme, 216, 150, true, null);
    picture.setMinHeight(150);
    var name = Ui.label("", "heading");
    var facts = Ui.label("", "soft");
    var best = Ui.button("Follow the best", "link", () -> session.follow.set(true));
    var card =
        Ui.column(
            8, "chosen", Ui.label("Selected", "soft"), name, picture, facts,
            Ui.row(
                8, Ui.button("Run it", "plain", () -> session.openPick(Session.Mode.RUN)),
                Ui.button("Analyse it", "plain", () -> session.openPick(Session.Mode.ANALYSE))),
            best);
    best.visibleProperty().bind(session.follow.not());
    Runnable show =
        () -> {
          Session.Picked picked = session.picked.get();
          Ui.show(card, picked != null);
          if (picked != null) {
            Genome genome = picked.genome();
            picture.show(genome, new String[0]);
            name.setText("Individual " + picked.pick().entry().id());
            facts.setText(
                "Born in generation " + picked.pick().entry().born() + "\n" + Words.count(genome.neurons().size(), "neuron")
                    + ", " + Words.count(genome.synapses().size(), "synapse"));
          }
        };
    session.picked.addListener((o, a, b) -> show.run());
    show.run();
    return card;
  }
}
