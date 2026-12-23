package nmode.windsor;

import java.util.ArrayList;
import java.util.List;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.layout.Priority;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import nmode.donnington.Calculation;
import nmode.donnington.Measure;

/** Measures one below the other, each with its name, its calculation, its sensors and its range. */
final class MeasuresEditor extends VBox {
  private final StringProperty text;
  private final VBox list = new VBox(16);
  private final List<Row> rows = new ArrayList<>();
  private boolean writing;

  MeasuresEditor(StringProperty text) {
    super(10);
    this.text = text;
    getChildren().addAll(list, Ui.button("Add a measure", "link", this::add));
    text.addListener((o, a, b) -> read());
    read();
  }

  /** The fields of one measure. */
  private final class Row extends VBox {
    final TextField name = Ui.field(120);
    final ComboBox<Calculation> calculation = new ComboBox<>(FXCollections.observableArrayList(Calculation.values()));
    final TextField sensors = Ui.field(200);
    final TextField from = Ui.field(64);
    final TextField to = Ui.field(64);

    Row(String name, Calculation c, String sensors, String from, String to) {
      super(6);
      this.name.setText(name);
      this.name.setPromptText("Name");
      this.sensors.setText(sensors);
      this.sensors.setPromptText("Sensors, like: contact*, body height");
      this.from.setText(from);
      this.to.setText(to);
      this.from.getStyleClass().add("number");
      this.to.getStyleClass().add("number");
      calculation.setValue(c);
      calculation.setMaxWidth(Double.MAX_VALUE);
      calculation.setButtonCell(new Cell());
      calculation.setCellFactory(view -> new Cell());
      var about = Ui.label(c.description(), "help");
      calculation.valueProperty().addListener(
          (o, a, b) -> {
            about.setText(b.description());
            write();
          });
      for (TextField field : List.of(this.name, this.sensors, this.from, this.to)) {
        field.textProperty().addListener((o, a, b) -> write());
      }
      HBox.setHgrow(this.name, Priority.ALWAYS);
      getChildren().addAll(
          Ui.row(8, this.name, Ui.button("Remove", "link", () -> remove(this))), calculation, about, this.sensors,
          Ui.row(8, Ui.label("Range", "soft"), this.from, Ui.label("to", "soft"), this.to));
    }

    String text() {
      return "%s = %s (%s) %s..%s".formatted(
          name.getText().strip(), calculation.getValue().label(), sensors.getText().strip(), from.getText().strip(),
          to.getText().strip());
    }
  }

  private static final class Cell extends ListCell<Calculation> {
    @Override
    protected void updateItem(Calculation item, boolean empty) {
      super.updateItem(item, empty);
      String label = empty || item == null ? "" : item.label();
      setText(label.isEmpty() ? "" : Character.toUpperCase(label.charAt(0)) + label.substring(1));
    }
  }

  private void add() {
    show(new Row("Measure " + (rows.size() + 1), Calculation.AVERAGE, "", "0", "1"));
    write();
  }

  private void show(Row row) {
    rows.add(row);
    list.getChildren().add(row);
  }

  private void remove(Row row) {
    rows.remove(row);
    list.getChildren().remove(row);
    write();
  }

  private void write() {
    writing = true;
    text.set(String.join("; ", rows.stream().map(Row::text).toList()));
    writing = false;
  }

  /** What another part of the program has put in. What is typed here and still wrong stays as it is. */
  private void read() {
    if (writing) {
      return;
    }
    List<Measure> all;
    try {
      all = Measure.parse(text.get());
    } catch (IllegalArgumentException e) {
      return; // The form says what is wrong.
    }
    rows.clear();
    list.getChildren().clear();
    for (Measure m : all) {
      show(new Row(m.name(), m.calculation(), String.join(", ", m.sensors()), Words.exact(m.from()), Words.exact(m.to())));
    }
  }
}
