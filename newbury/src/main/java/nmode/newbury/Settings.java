package nmode.newbury;

import nmode.donnington.Experiments;
import nmode.donnington.Parameter;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import nmode.wallingford.EvolutionSettings;
import nmode.wallingford.RunFolder;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lists settings, and sorts those from the command line into task and evolution. */
final class Settings {
  private Settings() {}

  /** What --set gave, for the task and for the evolution. */
  record Split(Map<String, String> task, Map<String, String> evolution) {}

  /** The built-in tasks and the experiments of this user. */
  static final Experiments TASKS = new Experiments(Experiments.usualFolder());

  static void printExperiments(PrintStream out, List<String> args) {
    new Arguments(args, List.of()).end();
    out.println("In " + TASKS.folder() + ":");
    for (Path file : TASKS.files()) {
      try {
        Task task = Experiments.from(file);
        out.printf("%n%s: %s%n", task.name(), file);
        print(out, task.parameters());
      } catch (IllegalArgumentException e) {
        out.printf("%n%s: cannot be used%n  %s%n", Experiments.name(file), e.getMessage().replace("\n", "\n  "));
      }
    }
    if (TASKS.files().isEmpty()) {
      out.println("  none yet. Begin one with: nmode new <Name> --robot <YARS file>");
    }
  }

  static void begin(PrintStream out, List<String> args) throws IOException {
    var arguments = new Arguments(args, List.of("robot", "yars"));
    String name = arguments.next("a name for the experiment, like Avoid");
    arguments.end();
    String robot = arguments.text("robot", null);
    if (robot == null) {
      throw new UsageException("Which robot? Add --robot <YARS file>");
    }
    out.println("Now write what counts as good in " + TASKS.begin(name, Path.of(robot), arguments.text("yars", "")));
    out.println("Then: nmode run <folder> --task " + name);
  }

  static void allow(PrintStream out, List<String> args) throws IOException {
    boolean sure = args.contains("--yes");
    var arguments = new Arguments(args.stream().filter(a -> !a.equals("--yes")).toList(), List.of());
    Path folder = Path.of(arguments.next("the folder of the run"));
    arguments.end();
    String source = RunFolder.source(folder);
    if (source == null) {
      out.println("This run has no experiment of its own; nothing to allow.");
    } else if (sure) {
      Experiments.allow(source);
      out.println("The experiment in " + folder + " may run now.");
    } else {
      out.println(source);
      out.println("This program can do whatever you can. If you trust it: nmode allow " + folder + " --yes");
    }
  }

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
