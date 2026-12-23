package nmode.donnington;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

/** The built-in tasks. */
public final class Tasks {
  private static final List<Task> ALL =
      List.of(
          new BuiltIn(
              "pole",
              "A cart balances a pole of one or more segments",
              SegmentedPole.PARAMETERS,
              List.of("segments", "speeds"),
              SegmentedPole::new),
          new BuiltIn(
              "old-pole",
              "The pole demo of the original ISEE with its mistakes, for comparison only",
              OldPole.PARAMETERS,
              List.of("speeds"),
              OldPole::new),
          new BuiltIn(
              "parity", "Say whether an odd number of inputs is on", Parity.PARAMETERS, List.of("inputs"),
              Parity::new),
          new BuiltIn("yars", "A robot in the simulator YARS", Yars.PARAMETERS,
              List.of("executable", "configuration", "inputs"), Yars::new));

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
      String name, String description, List<Parameter> parameters, List<String> fixed,
      Function<Values, Environment> simulator)
      implements Task {
    BuiltIn {
      parameters = Stream.concat(parameters.stream(), Measured.PARAMETERS.stream()).toList();
    }

    @Override
    public List<Trait> traits(Values values) {
      List<Measure> measures = Measure.parse(values.text("measures"));
      return !measures.isEmpty()
          ? measures.stream().map(Measure::trait).toList()
          : name.equals("yars") && !values.text("forward").isBlank() ? Walking.TRAITS : List.of();
    }

    @Override
    public Environment create(Values values) {
      return Measured.around(simulator.apply(values), values);
    }
  }
}
