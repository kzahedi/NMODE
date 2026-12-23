package nmode.windsor;

import nmode.donnington.Parameter;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/** The text that a person has typed for a list of settings, what is wrong with it and what has changed. */
final class Form {
  /** One setting. */
  final class Field {
    final Parameter parameter;
    final StringProperty text = new SimpleStringProperty("");
    /** What is wrong, empty if nothing is. */
    final StringProperty problem = new SimpleStringProperty("");
    /** Whether it differs from what the form was filled with. */
    final BooleanProperty changed = new SimpleBooleanProperty();
    private String before = "";

    private Field(Parameter parameter) {
      this.parameter = parameter;
      text.addListener((o, a, b) -> check());
    }

    void set(String value) {
      text.set(shown(value));
    }

    private void check() {
      String value = text.get().strip();
      try {
        new Values(List.of(parameter), Map.of(parameter.name(), value));
        problem.set("");
        changed.set(!value().equals(before));
      } catch (IllegalArgumentException e) {
        problem.set(withoutName(e.getMessage()));
        changed.set(true);
      }
      count();
    }

    /** Numbers in one spelling, so that 0.20 is no change from 0.2. */
    private String value() {
      String value = text.get().strip();
      return switch (parameter.kind()) {
        case NUMBER -> Double.toString(Double.parseDouble(value));
        case WHOLE -> Long.toString(Long.parseLong(value));
        case SWITCH, TEXT, FILE, MEASURES -> value;
      };
    }

    private String shown(String value) {
      return parameter.kind() == Parameter.Kind.NUMBER ? Words.exact(Double.parseDouble(value)) : value;
    }

    boolean isAbout(String message) {
      return message.startsWith(parameter.name() + " ") || message.startsWith(parameter.name() + ":");
    }

    private String withoutName(String message) {
      String rest = isAbout(message) ? message.substring(parameter.name().length() + 1).strip() : message;
      int not = rest.indexOf(", not ");
      rest = not < 0 ? rest : rest.substring(0, not);
      return Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
    }
  }

  private final Map<String, Field> fields = new LinkedHashMap<>();
  private final List<Parameter> parameters;
  private final ReadOnlyIntegerWrapper changes = new ReadOnlyIntegerWrapper();
  private final ReadOnlyIntegerWrapper problems = new ReadOnlyIntegerWrapper();

  /** Starts with the standard values. */
  Form(List<Parameter> parameters) {
    this.parameters = List.copyOf(parameters);
    parameters.forEach(p -> fields.put(p.name(), new Field(p)));
    fill(new Values(parameters, Map.of()));
  }

  Field field(String name) {
    return fields.get(name);
  }

  List<Field> fields() {
    return new ArrayList<>(fields.values());
  }

  /** Shows these values. From now on, changes are counted against them. */
  void fill(Values values) {
    for (Field f : fields.values()) {
      String value = values.text(f.parameter.name());
      f.before = f.parameter.kind() == Parameter.Kind.NUMBER ? Double.toString(Double.parseDouble(value)) : value;
      f.set(value);
      f.check();
    }
  }

  /** The same, but what someone has typed since the last time stays. */
  void refill(Values values) {
    var typed = new LinkedHashMap<Field, String>();
    fields.values().stream().filter(f -> f.changed.get()).forEach(f -> typed.put(f, f.text.get()));
    fill(values);
    typed.forEach((field, text) -> field.text.set(text));
  }

  /** Types these values, as a person would. */
  void type(Values values) {
    fields.values().forEach(f -> f.set(values.text(f.parameter.name())));
  }

  /** Types the standard value into every field. */
  void standard() {
    fields.values().forEach(f -> f.set(f.parameter.standard()));
  }

  /** The values; throws an exception that says what is wrong if something is. */
  Values values() {
    var all = new LinkedHashMap<String, String>();
    for (Field f : fields.values()) {
      if (!f.problem.get().isEmpty()) {
        throw new IllegalArgumentException(Words.label(f.parameter.name()) + ": " + f.problem.get());
      }
      all.put(f.parameter.name(), f.value());
    }
    return new Values(parameters, all);
  }

  /**
   * Marks the field that a message is about, if it starts with the name of one. Some mistakes show only when the
   * simulator starts, for example a start angle beyond the limit.
   */
  boolean blame(String message) {
    for (Field f : fields.values()) {
      if (f.isAbout(message)) {
        f.problem.set(f.withoutName(message));
        count();
        return true;
      }
    }
    return false;
  }

  /** Marks a field for a mistake that shows only together with another one, until something is typed. */
  void mark(String name, String problem) {
    field(name).problem.set(problem);
    count();
  }

  /** Looks at every field again, so that old marks go. */
  void check() {
    fields.values().forEach(Field::check);
  }

  private void count() {
    changes.set((int) fields.values().stream().filter(f -> f.changed.get()).count());
    problems.set((int) fields.values().stream().filter(f -> !f.problem.get().isEmpty()).count());
  }

  /** How many fields differ from what the form was filled with. */
  ReadOnlyIntegerProperty changes() {
    return changes.getReadOnlyProperty();
  }

  /** How many fields are wrong. */
  ReadOnlyIntegerProperty problems() {
    return problems.getReadOnlyProperty();
  }
}
