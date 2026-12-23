package mockup;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;
import javax.imageio.ImageIO;

/**
 * Clickable draft of the new ISEE window. The evolution, the pole and the analysis are small stand-ins, not the engine.
 *
 * <p>With {@code --pictures=<folder>} it writes a picture of each mode instead of opening a window.
 */
public final class MockUp extends Application {
  private final BorderPane root = new BorderPane();
  private Session session;
  private EvolveView evolve;
  private RunView run;
  private AnalyseView analyse;

  public static void main(String[] args) {
    launch(args);
  }

  @Override
  public void start(Stage stage) {
    Theme.loadFonts();
    session = new Session();
    evolve = new EvolveView(session);
    run = new RunView(session);
    analyse = new AnalyseView(session);
    root.setTop(top());
    root.setLeft(sidebar());
    root.setCenter(new StackPane(evolve, run, analyse));
    root.getStyleClass().add("window");
    Runnable show = () -> {
      evolve.setVisible(session.mode.get() == Session.Mode.EVOLVE);
      run.setVisible(session.mode.get() == Session.Mode.RUN);
      analyse.setVisible(session.mode.get() == Session.Mode.ANALYSE);
    };
    session.mode.addListener((o, a, b) -> show.run());
    show.run();
    var screen = Screen.getPrimary().getVisualBounds();
    root.setStyle(Theme.css());
    Theme.DARK.addListener((o, a, b) -> root.setStyle(Theme.css()));

    var scene = new Scene(root, Math.min(1700, screen.getWidth() - 60), Math.min(1040, screen.getHeight() - 60));
    scene.getStylesheets().add(MockUp.class.getResource("style.css").toExternalForm());
    keys(scene);
    String pictures = getParameters().getNamed().get("pictures");
    if (pictures != null) {
      stage.setOpacity(0);
      stage.setScene(scene);
      stage.show();
      for (int n : new int[] {1, 5, 10, 20, 40, 80}) {
        var g = session.run.get().generations.get(n - 1);
        System.out.printf("%d best %.1f mean %.1f neurons %d synapses %d%n", n, g.best().fitness(), g.mean(),
            g.best().individual().genome().neurons(), g.best().individual().genome().synapses().size());
      }
      takePictures(scene, new File(pictures));
      return;
    }
    stage.setTitle("ISEE mock-up");
    stage.setMinWidth(1180);
    stage.setMinHeight(760);
    stage.setScene(scene);
    stage.show();
  }

  private void keys(Scene scene) {
    Session.Mode[] modes = Session.Mode.values();
    KeyCode[] digits = {KeyCode.DIGIT1, KeyCode.DIGIT2, KeyCode.DIGIT3};
    for (int i = 0; i < modes.length; i++) {
      Session.Mode mode = modes[i];
      scene.getAccelerators().put(
          new KeyCodeCombination(digits[i], KeyCombination.SHORTCUT_DOWN), () -> session.mode.set(mode));
    }
    scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
      if (e.getCode() == KeyCode.SPACE && !(e.getTarget() instanceof TextInputControl)) {
        if (session.mode.get() == Session.Mode.EVOLVE) {
          evolve.toggle();
        } else if (session.mode.get() == Session.Mode.RUN) {
          run.toggle();
        }
        e.consume();
      }
    });
  }

  private Node top() {
    var modes = Ui.choice(session.mode, m -> m.label, Session.Mode.values());
    modes.getStyleClass().add("modes");
    var dark = new ToggleButton("Dark");
    dark.getStyleClass().add("plain");
    dark.selectedProperty().bindBidirectional(Theme.DARK);
    var message = Ui.label("", "soft");
    message.textProperty().bind(session.message);
    var hide = new PauseTransition(Duration.seconds(4));
    hide.setOnFinished(e -> session.message.set(""));
    session.message.addListener((o, a, b) -> hide.playFromStart());
    var bar = Ui.row(
        16, Ui.label("ISEE", "name"), modes, Ui.space(), message,
        Ui.label("Mock-up: simplified calculations, not the real engine", "badge"), dark);
    bar.getStyleClass().add("top");
    return bar;
  }

  private Node sidebar() {
    var list = Ui.column(2, "runs", Ui.label("Experiments", "heading"), Ui.label("Pole, 1 segment", "group"));
    for (Session.Run each : session.runs) {
      var button = new ToggleButton(each.name);
      button.setMaxWidth(Double.MAX_VALUE);
      Runnable text = () -> button.setText(
          each.name + (each.playing.get() ? ", running" : ", generation " + each.last().number()));
      each.playing.addListener((o, a, b) -> text.run());
      text.run();
      button.setSelected(session.run.get() == each);
      button.setOnAction(e -> {
        button.setSelected(true);
        session.run.set(each);
      });
      session.run.addListener((o, a, b) -> button.setSelected(b == each));
      list.getChildren().add(button);
    }
    list.getChildren().addAll(
        Ui.label("Braitenberg vehicle", "group"), Ui.label("Needs YARS, planned for phase 3", "help"),
        Ui.button("New experiment", "link", () -> session.notInMockUp("Creating experiments")));

    var picture = new NetworkView(216, 150, true);
    var name = Ui.label("", "heading");
    var facts = Ui.label("", "soft");
    Runnable show = () -> {
      Evolution.Individual i = session.selected.get();
      picture.show(i.genome());
      name.setText("Individual " + i.id());
      facts.setText(
          "Born in generation " + i.born() + "\n" + i.genome().neurons() + " neurons, " + i.genome().synapses().size()
              + " synapses");
    };
    session.selected.addListener((o, a, b) -> show.run());
    show.run();
    var card = Ui.column(
        8, "chosen", Ui.label("Selected", "soft"), name, picture, facts,
        Ui.row(8, Ui.button("Run it", "plain", () -> session.mode.set(Session.Mode.RUN)),
            Ui.button("Analyse it", "plain", () -> {
              session.mode.set(Session.Mode.ANALYSE);
              analyse.tool.set(AnalyseView.Tool.CENTRALITY);
            })));
    var side = new VBox(list, Ui.space(), card);
    side.getStyleClass().add("sidebar");
    side.setMinWidth(248);
    side.setPrefWidth(248);
    return side;
  }

  private void takePictures(Scene scene, File folder) {
    folder.mkdirs();
    List<Runnable> scenes = List.of(
        () -> {},
        () -> session.mode.set(Session.Mode.RUN),
        () -> {
          ((NetworkView) run.lookup("#network")).choose(1);
          run.lookupAll(".slider").forEach(n -> ((javafx.scene.control.Slider) n).setValue(-1));
        },
        () -> ((javafx.scene.control.ToggleButton) root.lookupAll(".choice .toggle-button").stream()
            .filter(n -> ((ToggleButton) n).getText().equals("3 segments")).findFirst().orElseThrow()).fire(),
        () -> session.mode.set(Session.Mode.ANALYSE),
        () -> analyse.tool.set(AnalyseView.Tool.BASINS),
        () -> analyse.tool.set(AnalyseView.Tool.TRANSIENTS),
        () -> analyse.tool.set(AnalyseView.Tool.RETURN),
        () -> analyse.tool.set(AnalyseView.Tool.CENTRALITY),
        () -> {
          session.mode.set(Session.Mode.EVOLVE);
          Theme.DARK.set(true);
        });
    var timeline = new Timeline();
    for (int i = 0; i < scenes.size(); i++) {
      Runnable prepare = scenes.get(i);
      File file = new File(folder, "%d.png".formatted(i));
      timeline.getKeyFrames().add(new KeyFrame(Duration.seconds(1.6 * i + 0.5), e -> {
        prepare.run();
      }));
      timeline.getKeyFrames().add(new KeyFrame(Duration.seconds(1.6 * i + 1.9), e -> save(scene, file)));
    }
    timeline.setOnFinished(e -> Platform.exit());
    timeline.play();
  }

  private static void save(Scene scene, File file) {
    var image = scene.snapshot(null);
    int w = (int) image.getWidth();
    int h = (int) image.getHeight();
    var copy = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        copy.setRGB(x, y, image.getPixelReader().getArgb(x, y));
      }
    }
    try {
      ImageIO.write(copy, "png", file);
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
