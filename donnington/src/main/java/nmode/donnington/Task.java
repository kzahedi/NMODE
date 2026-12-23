package nmode.donnington;

import java.util.List;

/** A kind of task that can be chosen by name, for example "pole". Makes the simulators for it. */
public interface Task {
  String name();

  /** One short sentence. */
  String description();

  List<Parameter> parameters();

  /** Names for the values of {@link Environment#traits}. Without the settings for it, a simulator can also give none. */
  default List<String> traits() {
    return List.of();
  }

  /** A new simulator. Every thread that evaluates networks gets its own. */
  Environment create(Values values);
}
