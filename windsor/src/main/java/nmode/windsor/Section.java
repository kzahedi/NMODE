package nmode.windsor;

import javafx.beans.property.BooleanProperty;
import javafx.scene.Node;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;

/** A heading that opens and closes what is below it. */
final class Section extends VBox {
  Section(String title, BooleanProperty open, Node content) {
    super(10);
    var head = new ToggleButton();
    head.getStyleClass().add("section");
    head.setMaxWidth(Double.MAX_VALUE);
    Runnable show =
        () -> {
          head.setText((head.isSelected() ? "\u2212  " : "+  ") + title);
          Ui.show(content, head.isSelected());
        };
    head.setSelected(open.get());
    head.setOnAction(
        e -> {
          open.set(head.isSelected());
          show.run();
        });
    open.addListener(
        (o, a, b) -> {
          head.setSelected(b);
          show.run();
        });
    show.run();
    getChildren().addAll(head, content);
  }
}
