package nmode.windsor;

import nmode.donnington.Parameter;
import java.nio.file.Path;
import java.util.List;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** The settings of a {@link Form}, one below the other: name and value, a slider for chances, the explanation. */
final class FormView extends VBox {
  FormView(List<Form.Field> fields) {
    super(14);
    for (Form.Field field : fields) {
      getChildren().add(row(field));
    }
  }

  private static Node row(Form.Field field) {
    Parameter p = field.parameter;
    var name = Ui.label(Words.label(p.name()), "dial-name");
    var help = Ui.label(p.description(), "help");
    var box = new VBox(3);
    switch (p.kind()) {
      case NUMBER, WHOLE -> {
        TextField input = input(field, 84);
        input.getStyleClass().add("number");
        box.getChildren().add(Ui.row(8, name, Ui.space(), input));
        if (isChance(p)) {
          box.getChildren().add(slider(field));
        }
      }
      case SWITCH -> {
        var on = new SimpleObjectProperty<>(field.text.get().equals("true"));
        on.addListener((o, a, b) -> field.text.set(b.toString()));
        field.text.addListener((o, a, b) -> on.set(b.equals("true")));
        box.getChildren().add(Ui.row(8, name, Ui.space(), Ui.choice(on, b -> b ? "On" : "Off", List.of(true, false))));
      }
      case TEXT -> box.getChildren().addAll(name, input(field, 200));
      case FILE -> {
        TextField input = input(field, 200);
        HBox.setHgrow(input, Priority.ALWAYS);
        box.getChildren().addAll(name, Ui.row(8, input, Ui.button("Choose", "plain", () -> choose(field, input))));
      }
    }
    box.getChildren().add(help);
    Runnable show = () -> show(field, name, help);
    field.changed.addListener((o, a, b) -> show.run());
    field.problem.addListener((o, a, b) -> show.run());
    show.run();
    return box;
  }

  private static void show(Form.Field field, Label name, Label help) {
    String problem = field.problem.get();
    help.setText(problem.isEmpty() ? field.parameter.description() : problem);
    Ui.style(help, "problem-text", !problem.isEmpty());
    Ui.style(name, "changed", field.changed.get());
  }

  private static TextField input(Form.Field field, double width) {
    TextField input = Ui.field(width);
    input.textProperty().bindBidirectional(field.text);
    field.problem.addListener((o, a, b) -> Ui.style(input, "wrong", !b.isEmpty()));
    return input;
  }

  private static void choose(Form.Field field, Node beside) {
    var file = new FileChooser().showOpenDialog(beside.getScene().getWindow());
    if (file != null) {
      field.text.set(Path.of(file.getPath()).toString());
    }
  }

  /** A slider makes sense only if its steps of 0.01 can hit the standard value. */
  private static boolean isChance(Parameter p) {
    if (p.kind() != Parameter.Kind.NUMBER || p.min() != 0 || p.max() != 1) {
      return false;
    }
    double hundredths = Double.parseDouble(p.standard()) * 100;
    return Math.abs(hundredths - Math.rint(hundredths)) < 1e-9;
  }

  private static Slider slider(Form.Field field) {
    var slider = new Slider(field.parameter.min(), field.parameter.max(), 0);
    boolean[] updating = {false};
    Runnable follow =
        () -> {
          if (field.problem.get().isEmpty()) {
            updating[0] = true;
            slider.setValue(Double.parseDouble(field.text.get().strip()));
            updating[0] = false;
          }
        };
    follow.run();
    field.text.addListener((o, a, b) -> follow.run());
    slider.valueProperty().addListener(
        (o, a, b) -> {
          if (!updating[0]) {
            field.text.set(Words.exact(Math.round(b.doubleValue() * 100) / 100.0));
          }
        });
    return slider;
  }
}
