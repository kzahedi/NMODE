package mockup;

import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.property.Property;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Small building blocks. */
final class Ui {

  private Ui() {}

  static Label label(String text, String style) {
    var label = new Label(text);
    label.getStyleClass().add(style);
    label.setWrapText(true);
    label.setMinHeight(Region.USE_PREF_SIZE);
    return label;
  }

  static Button button(String text, String style, Runnable action) {
    var button = new Button(text);
    button.getStyleClass().add(style);
    button.setMinWidth(Region.USE_PREF_SIZE);
    button.setOnAction(e -> action.run());
    return button;
  }

  static Region space() {
    var region = new Region();
    HBox.setHgrow(region, Priority.ALWAYS);
    VBox.setVgrow(region, Priority.ALWAYS);
    return region;
  }

  static HBox row(double gap, Node... nodes) {
    var row = new HBox(gap, nodes);
    row.getStyleClass().add("row");
    return row;
  }

  static VBox column(double gap, String style, Node... nodes) {
    var column = new VBox(gap, nodes);
    column.getStyleClass().add(style);
    return column;
  }

  static ScrollPane scroll(Node content, double width) {
    var scroll = new ScrollPane(content);
    scroll.setFitToWidth(true);
    scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
    scroll.setMinWidth(width);
    scroll.setPrefWidth(width);
    scroll.setMaxWidth(width);
    return scroll;
  }

  /** Buttons of which exactly one is on. */
  @SafeVarargs
  static <T> HBox choice(Property<T> value, Function<T, String> name, T... options) {
    var group = new ToggleGroup();
    var box = new HBox();
    box.getStyleClass().add("choice");
    for (T option : options) {
      var button = new ToggleButton(name.apply(option));
      button.setMinWidth(Region.USE_PREF_SIZE);
      button.setToggleGroup(group);
      button.setSelected(option.equals(value.getValue()));
      button.setOnAction(e -> {
        button.setSelected(true);
        value.setValue(option);
      });
      value.addListener((o, a, b) -> button.setSelected(option.equals(b)));
      box.getChildren().add(button);
    }
    return box;
  }

  /** Name and value above, slider, explanation below. */
  static final class Dial extends VBox {
    final Slider slider;
    private final Label value;
    private final Label name;
    private final int digits;

    Dial(String name, String help, double min, double max, double start, int digits, Consumer<Double> changed) {
      super(2);
      this.digits = digits;
      this.name = label(name, "dial-name");
      value = label("", "dial-value");
      value.setMinWidth(Region.USE_PREF_SIZE);
      slider = new Slider(min, max, start);
      getChildren().addAll(row(8, this.name, space(), value), slider);
      if (!help.isEmpty()) {
        getChildren().add(label(help, "help"));
      }
      show();
      slider.valueProperty().addListener((o, a, b) -> {
        show();
        changed.accept(b.doubleValue());
      });
    }

    private void show() {
      value.setText(number(slider.getValue(), digits));
    }

    void mark(boolean changed) {
      value.getStyleClass().remove("changed");
      if (changed) {
        value.getStyleClass().add("changed");
      }
    }
  }

  static String number(double value, int digits) {
    String text = String.format(java.util.Locale.ROOT, "%." + digits + "f", value);
    return text.matches("-0(\\.0*)?") ? text.substring(1) : text.replace('-', '\u2212');
  }
}
