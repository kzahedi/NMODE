package nmode.donnington;

import java.util.List;
import java.util.Map;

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

  /** What the values of {@link Environment#traits} mean with these settings. */
  default List<Trait> traits(Values values) {
    return List.of();
  }

  /** The program text of an {@link Experiment}, which a run keeps, or null. */
  default String source() {
    return null;
  }

  /** Standard values for the evolution that fit this task; everything else has its usual one. */
  default Map<String, String> evolution() {
    return Map.of();
  }

  /** Parts of the robot that should share a network, see {@link Experiment#modules}. Empty: one network for all. */
  default List<String> modules() {
    return List.of();
  }

  /** A new simulator. Every thread that evaluates networks gets its own. */
  Environment create(Values values);
}
