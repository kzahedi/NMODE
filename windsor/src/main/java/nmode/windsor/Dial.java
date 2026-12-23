package nmode.windsor;

import java.util.function.DoubleConsumer;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

/** A number that can be moved with a slider or typed exactly. For changing a running network. */
final class Dial extends VBox {
  private final Slider slider;
  private final TextField field = Ui.field(84);
  private final Label help;
  private final String explanation;
  private boolean updating;
  /** The value in the field, which shows fewer digits. */
  private double exact;
  private String text = "";

  /**
   * @param changed gets every value while the slider moves
   * @param done called when the slider is let go or a number has been typed
   */
  Dial(String name, String explanation, double value, double range, DoubleConsumer changed, Runnable done) {
    super(2);
    this.explanation = explanation;
    slider = new Slider(-range, range, value);
    field.getStyleClass().add("number");
    help = Ui.label(explanation, "help");
    getChildren().addAll(Ui.row(8, Ui.label(name, "dial-name"), Ui.space(), field), slider, help);
    show(value);
    slider.valueProperty().addListener(
        (o, a, b) -> {
          if (!updating) {
            double rounded = Math.round(b.doubleValue() * 100) / 100.0;
            show(rounded);
            changed.accept(rounded);
          }
        });
    slider.valueChangingProperty().addListener(
        (o, a, b) -> {
          if (!b) {
            done.run();
          }
        });
    slider.setOnMouseReleased(e -> done.run());
    slider.setOnKeyReleased(e -> done.run());
    field.setOnAction(e -> typed(changed, done));
    field.focusedProperty().addListener(
        (o, a, b) -> {
          if (!b) {
            typed(changed, done);
          }
        });
  }

  private void typed(DoubleConsumer changed, Runnable done) {
    try {
      double value = field.getText().equals(text) ? exact : Double.parseDouble(field.getText().strip());
      if (!Double.isFinite(value)) {
        throw new NumberFormatException();
      }
      problem("");
      show(value);
      changed.accept(value);
      done.run();
    } catch (NumberFormatException e) {
      problem("Must be a number");
    }
  }

  private void problem(String text) {
    Ui.style(field, "wrong", !text.isEmpty());
    Ui.style(help, "problem-text", !text.isEmpty());
    help.setText(text.isEmpty() ? explanation : text);
  }

  /** Shows a value that was changed elsewhere. */
  void show(double value) {
    updating = true;
    if (Math.abs(value) > slider.getMax()) {
      slider.setMax(Math.abs(value));
      slider.setMin(-Math.abs(value));
    }
    slider.setValue(value);
    exact = value;
    text = Words.exact(Math.abs(value) < 1e6 ? Math.round(value * 1e5) / 1e5 : value);
    field.setText(text);
    problem("");
    updating = false;
  }
}
