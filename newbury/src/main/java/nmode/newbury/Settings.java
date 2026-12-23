package nmode.newbury;

import nmode.donnington.Parameter;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import nmode.wallingford.EvolutionSettings;
import java.io.PrintStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lists settings, and sorts those from the command line into task and evolution. */
final class Settings {
  private Settings() {}

  /** What --set gave, for the task and for the evolution. */
  record Split(Map<String, String> task, Map<String, String> evolution) {}

  static Split split(Map<String, String> given, Task task) {
    var forTask = new LinkedHashMap<String, String>();
    var forEvolution = new LinkedHashMap<String, String>();
    List<String> ofTask = task.parameters().stream().map(Parameter::name).toList();
    Values evolution = EvolutionSettings.standard();
    given.forEach(
        (name, value) -> {
          boolean known = evolution.asMap().containsKey(name);
          if (ofTask.contains(name)) {
            forTask.put(name, value);
          } else if (known) {
            forEvolution.put(name, value);
          } else {
            throw new UsageException(
                "Unknown setting %s. See: nmode tasks, nmode settings".formatted(name));
          }
        });
    return new Split(forTask, forEvolution);
  }

  static void printTasks(PrintStream out, List<String> args) {
    new Arguments(args, List.of()).end();
    for (Task task : Tasks.all()) {
      out.printf("%s: %s%n", task.name(), task.description());
      print(out, task.parameters());
      out.println();
    }
  }

  static void printEvolution(PrintStream out, List<String> args) {
    new Arguments(args, List.of()).end();
    EvolutionSettings.byGroup()
        .forEach(
            (group, parameters) -> {
              out.println(group);
              print(out, parameters);
              out.println();
            });
  }

  private static void print(PrintStream out, List<Parameter> parameters) {
    for (Parameter p : parameters) {
      out.printf("  %-20s %-10s %s%n", p.name(), p.standard(), p.description());
    }
  }
}
