package nmode.windsor;

import java.util.List;
import java.util.function.Function;
import javafx.beans.property.Property;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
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
    button.setMnemonicParsing(false);
    button.getStyleClass().add(style);
    button.setMinWidth(Region.USE_PREF_SIZE);
    button.setOnAction(e -> action.run());
    return button;
  }

  static TextField field(double width) {
    var field = new TextField();
    field.setPrefWidth(width);
    field.setMinWidth(Math.min(width, 60));
    return field;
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

  static ScrollPane scroll(Node content) {
    var scroll = new ScrollPane(content);
    scroll.setFitToWidth(true);
    scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
    return scroll;
  }

  static ScrollPane scroll(Node content, double width) {
    ScrollPane scroll = scroll(content);
    scroll.setMinWidth(width);
    scroll.setPrefWidth(width);
    scroll.setMaxWidth(width);
    return scroll;
  }

  /** Two parts side by side, or one below the other if there is no room. */
  static BorderPane pair(Region left, Region right) {
    var pane =
        new BorderPane() {
          @Override
          protected double computePrefHeight(double width) {
            place(width < 0 ? getWidth() : width);
            return super.computePrefHeight(width);
          }

          @Override
          protected double computeMinHeight(double width) {
            return computePrefHeight(width);
          }

          @Override
          protected double computeMinWidth(double height) {
            return 100;
          }

          @Override
          public void resize(double width, double height) {
            place(width);
            super.resize(width, height);
          }

          private void place(double width) {
            boolean fits = width <= 0 || left.prefWidth(-1) + right.prefWidth(-1) + 16 <= width;
            if (fits && getRight() == null) {
              setBottom(null);
              BorderPane.setMargin(right, Insets.EMPTY);
              setRight(right);
            } else if (!fits && getBottom() == null) {
              setRight(null);
              BorderPane.setMargin(right, new Insets(8, 0, 0, 0));
              setBottom(right);
            }
          }
        };
    pane.setCenter(left);
    BorderPane.setAlignment(left, Pos.CENTER_LEFT);
    return pane;
  }

  /** Buttons of which exactly one is on. */
  static <T> HBox choice(Property<T> value, Function<T, String> name, List<T> options) {
    var group = new ToggleGroup();
    var box = new HBox();
    box.getStyleClass().add("choice");
    box.setMaxWidth(Region.USE_PREF_SIZE);
    for (T option : options) {
      var button = new ToggleButton(name.apply(option));
      button.setMnemonicParsing(false); // Names may begin with an underscore.
      button.setMinWidth(Region.USE_PREF_SIZE);
      button.setToggleGroup(group);
      button.setSelected(option.equals(value.getValue()));
      button.setOnAction(
          e -> {
            button.setSelected(true);
            value.setValue(option);
          });
      value.addListener((o, a, b) -> button.setSelected(option.equals(b)));
      box.getChildren().add(button);
    }
    return box;
  }

  static void style(Node node, String style, boolean on) {
    node.getStyleClass().remove(style);
    if (on) {
      node.getStyleClass().add(style);
    }
  }

  static void show(Node node, boolean visible) {
    node.setVisible(visible);
    node.setManaged(visible);
  }
}
