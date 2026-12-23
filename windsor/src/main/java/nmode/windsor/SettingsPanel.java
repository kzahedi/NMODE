package nmode.windsor;

import nmode.wallingford.EvolutionSettings;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.Node;
import javafx.scene.layout.BorderPane;

/** The settings of the evolution at the right side, in groups that open and close. */
final class SettingsPanel extends BorderPane {
  SettingsPanel(Form form, Node foot) {
    this(form, null, foot);
  }

  /** @param first stands above the groups, or null */
  SettingsPanel(Form form, Node first, Node foot) {
    var list = Ui.column(16, "inspector", Ui.label("Parameters", "heading"));
    if (first != null) {
      list.getChildren().add(first);
    }
    EvolutionSettings.byGroup()
        .forEach(
            (group, parameters) -> {
              var fields = parameters.stream().map(p -> form.field(p.name())).toList();
              // Few runs have a learning rule, and its settings are many.
              var open = new SimpleBooleanProperty(!group.equals(EvolutionSettings.LEARNING));
              list.getChildren().add(new Section(group, open, new FormView(fields)));
            });
    list.getChildren().add(Ui.button("Set all to standard", "link", form::standard));
    setCenter(Ui.scroll(list, 300));
    setBottom(foot);
    getStyleClass().add("side");
  }
}
