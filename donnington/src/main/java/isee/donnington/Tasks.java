package isee.donnington;

import java.util.List;

/** The built-in tasks. */
public final class Tasks {
  private static final List<Task> ALL = List.of();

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
}
