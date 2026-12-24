package nmode.newbury;

import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import nmode.donnington.Environment;
import nmode.donnington.Task;
import nmode.donnington.Values;
import nmode.wallingford.Evolution;
import nmode.wallingford.EvolutionSettings;
import nmode.wallingford.Generation;
import nmode.wallingford.Individual;
import nmode.wallingford.Mirror;
import nmode.wallingford.ModuleFiles;
import nmode.wallingford.ModulePlan;
import nmode.wallingford.NetworkPlan;
import nmode.wallingford.NmodeImport;
import nmode.wallingford.PlanEditor;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Starts an evolution or goes on with one. */
final class Runs {
  private static final int GENERATIONS = 200;

  private final PrintStream out;

  Runs(PrintStream out) {
    this.out = out;
  }

  void run(List<String> args) throws IOException, InterruptedException {
    var arguments =
        new Arguments(
            args,
            List.of(
                "task", "config", "generations", "target", "set", "seed", "threads", "start", "transfer", "synapses",
                "rule",
                "mirror", "modules"));
    Path folder = Path.of(arguments.next("the folder for the run"));
    arguments.end();
    RunConfig config = config(arguments);
    // Everything is checked before the folder is made.
    long generations = arguments.whole("generations", GENERATIONS);
    double target = target(arguments);
    try (var evolution = new Evolution(config, threads(arguments));
        RunFolder run = RunFolder.create(folder, config, Settings.TASKS::named)) {
      go(run, evolution, generations, target);
    }
  }

  void resume(List<String> args) throws IOException, InterruptedException {
    var arguments = new Arguments(args, List.of("generations", "target", "threads"));
    Path folder = Path.of(arguments.next("the folder of the run"));
    arguments.end();
    int threads = threads(arguments);
    try (RunFolder run = RunFolder.open(folder, Settings.TASKS::named);
        Evolution evolution = run.resume(threads)) {
      int now = evolution.state().generation();
      out.println("Goes on after generation " + now);
      go(run, evolution, arguments.whole("generations", now + GENERATIONS), target(arguments));
    }
  }

  private static double target(Arguments arguments) {
    return arguments.number("target", Double.POSITIVE_INFINITY);
  }

  private static int threads(Arguments arguments) {
    long threads = arguments.whole("threads", Runtime.getRuntime().availableProcessors());
    if (threads < 1 || threads > 10_000) {
      throw new UsageException("--threads must be at least 1");
    }
    return (int) threads;
  }

  private static RunConfig config(Arguments arguments) throws IOException {
    String file = arguments.text("config", null);
    String taskName = arguments.text("task", null);
    if ((file == null) == (taskName == null)) {
      throw new UsageException("Give either --task or --config");
    }
    Task task;
    long seed = 1;
    Map<String, String> taskSettings = new HashMap<>();
    Map<String, String> evolution = new HashMap<>();
    NetworkPlan network = NetworkPlan.STANDARD;
    List<RunConfig.Change> changes = List.of();
    if (file != null) {
      RunConfig given = RunFolder.readConfig(Files.readString(Path.of(file)), file, Settings.TASKS::named);
      task = given.task();
      seed = given.seed();
      taskSettings.putAll(given.taskSettings().asMap());
      evolution.putAll(given.evolution().asMap());
      network = given.network();
      changes = given.changes();
    } else {
      task = Settings.TASKS.named(taskName);
    }
    Settings.Split changed = Settings.split(arguments.settings(), task);
    taskSettings.putAll(changed.task());
    evolution.putAll(changed.evolution());
    var values = new Values(task.parameters(), taskSettings);
    return new RunConfig(
        arguments.whole("seed", seed),
        task,
        values,
        inParts(arguments, network, task, values),
        EvolutionSettings.of(task, evolution),
        changes);
  }

  private static NetworkPlan network(Arguments arguments, NetworkPlan given) throws IOException {
    String start = arguments.text("start", null);
    if (start != null) {
      return NetworkPlan.from(Convert.read(Path.of(start)));
    }
    String transfer = arguments.text("transfer", null);
    String synapses = arguments.text("synapses", null);
    String rule = arguments.text("rule", null);
    if (transfer == null && synapses == null && rule == null) {
      return given;
    }
    return new NetworkPlan(
        transfer == null ? given.transfer() : Transfer.valueOf(oneOf("transfer", transfer, "tanh", "sigmoid")),
        synapses == null
            ? given.synapseMode()
            : SynapseMode.valueOf(oneOf("synapses", synapses, "conventional", "dynamic")),
        rule == null ? given.learningRule() : rule,
        null);
  }

  private static NetworkPlan inParts(Arguments arguments, NetworkPlan given, Task task, Values values)
      throws IOException {
    NetworkPlan plan = network(arguments, given);
    String file = arguments.text("modules", null);
    boolean ownParts = arguments.text("config", null) == null && !task.modules().isEmpty();
    if (file == null && ownParts && arguments.text("mirror", null) == null && arguments.text("start", null) == null) {
      try (Environment environment = task.create(values)) {
        return new NetworkPlan(plan.transfer(), plan.synapseMode(), plan.learningRule(), null)
            .withModules(
                PlanEditor.propose(
                    ModulePlan.names(environment.spec().sensors()), ModulePlan.names(environment.spec().motors()), task.modules())
                    .plan());
      }
    }
    if (file == null) {
      return mirrored(arguments, plan.withMirror(given.mirror()).withModules(given.modules()), task, values);
    }
    if (arguments.text("mirror", null) != null || arguments.text("start", null) != null) {
      throw new UsageException("--modules cannot be used together with --mirror or --start");
    }
    // Only the simulator knows the sensors and motors.
    try (Environment environment = task.create(values)) {
      NmodeImport.Result found = ModuleFiles.read(Path.of(file), environment.spec());
      found.notes().forEach(System.err::println);
      return new NetworkPlan(plan.transfer(), plan.synapseMode(), plan.learningRule(), null)
          .withModules(found.plan());
    }
  }

  private static NetworkPlan mirrored(Arguments arguments, NetworkPlan plan, Task task, Values values) {
    String words = arguments.text("mirror", null);
    if (words == null) {
      return plan;
    }
    String[] sides = words.split("/", -1);
    if (sides.length != 2) {
      throw new UsageException("--mirror needs two words that tell the sides apart, like left/right");
    }
    // Only the simulator knows the names.
    try (Environment environment = task.create(values)) {
      return plan.withMirror(Mirror.of(environment.spec(), sides[0], sides[1]));
    } catch (IllegalArgumentException e) {
      throw new UsageException(e.getMessage());
    }
  }

  private static String oneOf(String option, String value, String... allowed) {
    if (!List.of(allowed).contains(value)) {
      throw new UsageException("--%s must be one of %s".formatted(option, String.join(", ", allowed)));
    }
    return value.toUpperCase(Locale.ROOT);
  }

  private void go(RunFolder run, Evolution evolution, long last, double target)
      throws IOException, InterruptedException {
    out.println("generation  evaluated  best fitness  mean fitness  hidden  synapses");
    long next = evolution.state().generation() + 1;
    while (evolution.state().generation() < last) {
      Generation generation = evolution.next();
      run.append(generation, evolution);
      Individual best = generation.fittest();
      boolean reached = best.fitness() >= target;
      // Fewer lines the longer it runs.
      if (generation.number() >= next || reached || generation.number() == last) {
        out.printf(
            Locale.ROOT,
            "%10d %10d %13.3f %13.3f %7d %9d%n",
            generation.number(),
            generation.individuals().size(),
            best.fitness(),
            generation.mean(Individual::fitness),
            best.hidden(),
            best.genome().synapses().size());
        next = generation.number() + Math.max(1, generation.number() / 10);
      }
      if (reached) {
        out.printf(Locale.ROOT, "Reached %s in generation %d%n", target, generation.number());
        return;
      }
    }
  }
}
