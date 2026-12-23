package nmode.donnington;

import java.util.List;

/** A kind of task that can be chosen by name, for example "pole". Makes the simulators for it. */
public interface Task {
  String name();

  /** One short sentence. */
  String description();

  List<Parameter> parameters();

  /** The settings that decide which sensors and motors there are. They cannot change while networks evolve. */
  default List<String> fixed() {
    return List.of();
  }

  /** The settings that can change while networks evolve. */
  default List<Parameter> changeable() {
    return parameters().stream().filter(p -> !fixed().contains(p.name())).toList();
  }

  /** Names for the values of {@link Environment#traits}. Without the settings for it, a simulator can also give none. */
  default List<String> traits() {
    return List.of();
  }

  /** A new simulator. Every thread that evaluates networks gets its own. */
  Environment create(Values values);
}
