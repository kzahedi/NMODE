package nmode.donnington;

import java.util.List;
import java.util.function.Function;

/** The built-in tasks. */
public final class Tasks {
  private static final List<Task> ALL =
      List.of(
          new BuiltIn(
              "pole",
              "A cart balances a pole of one or more segments",
              SegmentedPole.PARAMETERS,
              SegmentedPole::new),
          new BuiltIn(
              "old-pole",
              "The pole demo of the original ISEE with its mistakes, for comparison only",
              OldPole.PARAMETERS,
              OldPole::new),
          new BuiltIn(
              "parity", "Say whether an odd number of inputs is on", Parity.PARAMETERS, Parity::new),
          new BuiltIn("yars", "A robot in the simulator YARS", Yars.PARAMETERS, Yars::new));

  private Tasks() {}

  public static List<Task> all() {
    return ALL;
  }

  public static Task named(String name) {
    for (Task task : ALL) {
      if (task.name().equals(name)) {
        return task;
      }
    }
    throw new IllegalArgumentException(
        "Unknown task \"%s\". Known: %s".formatted(name, ALL.stream().map(Task::name).toList()));
  }

  private record BuiltIn(
      String name, String description, List<Parameter> parameters, Function<Values, Environment> simulator)
      implements Task {
    @Override
    public List<String> traits() {
      return name.equals("yars") ? Walking.TRAITS : List.of();
    }

    @Override
    public Environment create(Values values) {
      return simulator.apply(values);
    }
  }
}
