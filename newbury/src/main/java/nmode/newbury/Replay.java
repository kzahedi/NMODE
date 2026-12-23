package nmode.newbury;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.donnington.Channel;
import nmode.donnington.Environment;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Trial;
import nmode.donnington.Values;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Tries a network in its task. */
final class Replay {
  private Replay() {}

  static void replay(PrintStream out, List<String> args) throws IOException {
    var arguments = new Arguments(args, List.of("task", "id", "trials", "seed", "set", "trace"));
    Path from = Path.of(arguments.next("a network or the folder of a run"));
    arguments.end();
    Genome genome;
    Task task;
    boolean randomActivity = true;
    var settings = new HashMap<String, String>();
    if (Files.isDirectory(from)) {
      RunFolder run = RunFolder.open(from, Tasks::named);
      RunConfig config = run.config();
      long id = arguments.whole("id", -1);
      genome = id < 0 ? Convert.read(from.resolve("best.json")) : run.genome(id);
      task = config.task();
      settings.putAll(config.taskAt(Integer.MAX_VALUE).asMap());
      randomActivity = config.evolution().on("randomActivity");
    } else {
      String name = arguments.text("task", null);
      if (name == null) {
        throw new UsageException("Which task? Add --task <name>");
      }
      genome = Convert.read(from);
      task = Tasks.named(name);
    }
    settings.putAll(arguments.settings());
    long trials = arguments.whole("trials", 10);
    long seed = arguments.whole("seed", 1);
    String trace = arguments.text("trace", null);
    try (Environment environment = task.create(new Values(task.parameters(), settings))) {
      double sum = 0;
      out.println("trial      steps    fitness");
      for (long t = 0; t < trials; t++) {
        var trial = new Trial(new Network(genome), environment, seed + t, randomActivity);
        if (t == 0 && trace != null) {
          trace(trial, environment, Path.of(trace));
        } else {
          trial.finish();
        }
        sum += trial.fitness();
        out.printf(Locale.ROOT, "%5d %10d %10.3f%n", t + 1, trial.steps(), trial.fitness());
      }
      out.printf(Locale.ROOT, "%5s %10s %10.3f%n", "mean", "", sum / trials);
    }
  }

  private static void trace(Trial trial, Environment environment, Path file) throws IOException {
    int size = trial.network().size();
    try (var csv = new PrintWriter(Files.newBufferedWriter(file))) {
      var line = new StringBuilder("step");
      environment.spec().sensors().stream().map(Channel::name).forEach(n -> line.append(',').append(n));
      environment.spec().motors().stream().map(Channel::name).forEach(n -> line.append(',').append(n));
      for (int i = 0; i < size; i++) {
        line.append(",output").append(i);
      }
      csv.println(line);
      while (!trial.finished()) {
        double[] sensors = trial.sensors();
        trial.step();
        line.setLength(0);
        line.append(trial.steps());
        for (double s : sensors) {
          line.append(',').append(s);
        }
        for (double m : trial.motors()) {
          line.append(',').append(m);
        }
        for (int i = 0; i < size; i++) {
          line.append(',').append(trial.network().output(i));
        }
        csv.println(line);
      }
    }
  }
}
