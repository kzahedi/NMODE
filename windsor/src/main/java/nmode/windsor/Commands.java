package nmode.windsor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import nmode.wallingford.PlanEditor;
import nmode.donnington.Experiments;
import nmode.cholsey.Genome;
import nmode.donnington.Parameter;
import nmode.donnington.Trait;
import nmode.donnington.Task;
import nmode.donnington.Values;
import nmode.wallingford.Evolution;
import nmode.wallingford.EvolutionSettings;
import nmode.wallingford.ModuleFiles;
import nmode.wallingford.ModulePlan;
import nmode.wallingford.NetworkPlan;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder.Entry;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import javax.imageio.ImageIO;

/**
 * What other programs may ask of the window, see {@link Door}. Everything they do can be seen in the window, and a
 * person can do the same there. Only for the thread of the window.
 */
final class Commands {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final int MORE = 200;
  /** An individual counts as well tested from this number of generations on. */
  private static final int TESTED = 4;

  private final Session session;
  private final Supplier<BufferedImage> picture;

  Commands(Session session, Supplier<BufferedImage> picture) {
    this.session = session;
    this.picture = picture;
  }

  /** The answer fails with a message for people if something is wrong. */
  CompletableFuture<ObjectNode> obey(String what, JsonNode with) {
    try {
      return switch (what) {
        case "status" -> CompletableFuture.completedFuture(status());
        case "run_info" -> run(with).thenApply(item -> info(item, with));
        case "settings" -> run(with).thenApply(this::settings);
        case "open_run" -> open(with);
        case "select_run" -> session.select(named(text(with, "run"))).thenApply(item -> brief(item));
        case "experiments" -> experiments();
        case "new_experiment" -> begin(with);
        case "new_run" -> prepare(with).thenCompose(config -> create(config, with));
        case "fill_form" -> prepare(with).thenApply(config -> fill(config));
        case "continue" -> selected(with).thenApply(item -> goOn(item, with));
        case "pause" -> selected(with).thenApply(this::pause);
        case "stop" -> selected(with).thenApply(this::stop);
        case "change_settings" -> selected(with).thenApply(item -> change(item, with));
        case "show" -> show(with);
        case "save_network" -> run(with).thenCompose(item -> save(item, with));
        case "picture" -> picture();
        default -> throw new IllegalArgumentException("This window does not know \"" + what + "\"");
      };
    } catch (IllegalArgumentException e) {
      return CompletableFuture.failedFuture(e);
    }
  }

  // What there is

  private ObjectNode status() {
    ObjectNode all = JSON.createObjectNode();
    all.put("view", session.mode.get().label);
    all.put("newExperimentForm", session.setup.get());
    all.put("selected", session.item.get() == null ? null : session.item.get().name);
    all.put("folderForNewRuns", session.folder.toString());
    all.put("threads", session.threads);
    ArrayNode runs = all.putArray("runs");
    session.items.forEach(item -> runs.add(brief(item)));
    return all;
  }

  private ObjectNode brief(RunItem item) {
    ObjectNode one = JSON.createObjectNode();
    one.put("run", item.name).put("task", item.group).put("folder", item.path.toString()).put("started", item.started.toString());
    one.put("generation", item.generation()).put("state", state(item));
    if (item.run != null) {
      if (item.run.state().busy()) {
        one.put("pausesAt", item.run.until());
      }
      Evolution.Progress progress = item.run.progress();
      if (progress != null) {
        one.putObject("presentGeneration").put("tested", progress.done()).put("of", progress.total())
            .put("betterHalfAgain", progress.again());
      }
      if (!item.run.problem().isEmpty()) {
        one.put("problem", item.run.problem());
      }
      if (!item.run.latest().isEmpty()) {
        one.put("bestFitness", round(History.fittest(item.run.latest()).fitness()));
      }
    } else if (!item.problem.isEmpty()) {
      one.put("problem", item.problem);
    }
    return one;
  }

  private static String state(RunItem item) {
    if (item.run == null) {
      return "not opened";
    }
    return item.run.elsewhere() ? "another program evolves it" : item.run.state().name().toLowerCase(Locale.ROOT);
  }

  private ObjectNode info(RunItem item, JsonNode with) {
    RunController run = item.run;
    ObjectNode all = brief(item);
    List<History.Slice> slices = run.history().slices();
    int generations = whole(with, "generations", 10, 0, 1000);
    ArrayNode curve = all.putArray("generations");
    for (History.Slice slice : slices.subList(Math.max(0, slices.size() - generations), slices.size())) {
      Entry best = History.fittest(slice.everyone());
      curve.addObject().put("generation", slice.generation()).put("evaluated", slice.everyone().size())
          .put("bestFitness", round(best.fitness())).put("best", best.id())
          .put(
              "meanFitness",
              round(slice.everyone().stream().mapToDouble(Entry::fitness).filter(Double::isFinite).average().orElse(0)));
    }

    // One score can be luck, so the average over all generations of an individual counts.
    var scores = new LinkedHashMap<Long, List<Double>>();
    var last = new LinkedHashMap<Long, Entry>();
    for (History.Slice slice : slices) {
      for (Entry e : slice.everyone()) {
        scores.computeIfAbsent(e.id(), id -> new ArrayList<>()).add(e.fitness());
        last.put(e.id(), e);
      }
    }
    List<Trait> traits = run.traits();
    int best = whole(with, "best", 5, 0, 100);
    ArrayNode tested = all.putArray("bestAverages");
    last.values().stream()
        .filter(e -> scores.get(e.id()).size() >= TESTED)
        .sorted(Comparator.comparingDouble((Entry e) -> -average(scores.get(e.id()))))
        .limit(best)
        .forEach(e -> tested.add(person(e, scores.get(e.id()), traits)));
    ArrayNode latest = all.putArray("bestOfLatestGeneration");
    run.latest().stream()
        .sorted(Comparator.comparingDouble((Entry e) -> -e.fitness()))
        .limit(best)
        .forEach(e -> latest.add(person(e, scores.getOrDefault(e.id(), List.of(e.fitness())), traits)));
    return all;
  }

  private static ObjectNode person(Entry e, List<Double> scores, List<Trait> traits) {
    ObjectNode one = JSON.createObjectNode();
    one.put("individual", e.id()).put("fitness", round(e.fitness())).put("averageFitness", round(average(scores)));
    one.put("generationsTested", scores.size()).put("born", e.born()).put("parent", e.parent());
    if (e.mate() >= 0) {
      one.put("secondParent", e.mate());
    }
    one.put("hidden", e.hidden()).put("synapses", e.synapses());
    if (!traits.isEmpty() && e.traits().size() == traits.size()) {
      ObjectNode behaviour = one.putObject("behaviour");
      for (int i = 0; i < traits.size(); i++) {
        behaviour.put(traits.get(i).name(), round(traits.get(i).value(e.traits().get(i))));
      }
    }
    return one;
  }

  private static double average(List<Double> values) {
    return values.stream().mapToDouble(v -> v).average().orElse(Double.NEGATIVE_INFINITY);
  }

  private static double round(double value) {
    return Double.isFinite(value) ? Math.round(value * 1000) / 1000.0 : value;
  }

  private ObjectNode settings(RunItem item) {
    ObjectNode all = JSON.createObjectNode();
    all.put("run", item.name).put("seed", item.run.config().seed());
    ObjectNode evolution = all.putObject("evolution");
    Values now = item.run.settings();
    EvolutionSettings.byGroup().forEach(
        (group, parameters) -> {
          ArrayNode list = evolution.putArray(group);
          parameters.forEach(p -> list.add(setting(p, now)));
        });
    ArrayNode task = all.putArray("task");
    List<Parameter> changeable = item.run.config().task().changeable();
    Values ofTask = item.run.taskSettings();
    ofTask.parameters().forEach(
        p -> task.add(setting(p, ofTask).put("canChangeDuringRun", changeable.contains(p))));
    return all;
  }

  private static ObjectNode setting(Parameter p, Values values) {
    ObjectNode one = JSON.createObjectNode();
    one.put("name", p.name()).put("value", values.text(p.name())).put("standard", p.standard());
    if (p.kind() == Parameter.Kind.NUMBER || p.kind() == Parameter.Kind.WHOLE) {
      one.put("from", p.min()).put("to", p.max());
    }
    return one.put("about", p.description());
  }

  // Runs

  private CompletableFuture<ObjectNode> open(JsonNode with) {
    Path path = path(with, "folder");
    if (Files.exists(path.resolve("config.json"))) {
      return session.openRun(path).thenApply(this::brief);
    }
    if (!Files.isDirectory(path)) {
      throw new IllegalArgumentException("There is no folder " + path);
    }
    return session.findRuns(path).thenApply(
        found -> {
          if (found == 0) {
            throw new IllegalArgumentException("There are no runs in " + path);
          }
          return status();
        });
  }

  /** The settings for a new run: those of a file or of another run, with changes. */
  private CompletableFuture<RunConfig> prepare(JsonNode with) {
    boolean file = with.hasNonNull("config");
    boolean experiment = with.hasNonNull("experiment");
    if ((file ? 1 : 0) + (experiment ? 1 : 0) + (with.hasNonNull("like") ? 1 : 0) != 1) {
      throw new IllegalArgumentException(
          "Give one of these: experiment, a name or a .java file; config, a file with settings; or like, the name of a run");
    }
    if (experiment) {
      return fresh(session.experiments.named(text(with, "experiment")), with);
    }
    CompletableFuture<RunConfig> base =
        file
            ? session.settingsIn(path(with, "config"))
            : session.load(named(text(with, "like"))).thenApply(Commands::present);
    CompletableFuture<RunConfig> changed = base.thenApply(config -> changed(config, with));
    if (with.hasNonNull("plan")) {
      Path plan = path(with, "plan");
      return changed.thenCompose(config -> withPlan(config, plan));
    }
    if (with.hasNonNull("beginWithBestOf")) {
      RunItem from = named(text(with, "beginWithBestOf"));
      return changed.thenCompose(config -> session.load(from).thenCompose(item -> withBest(config, item)));
    }
    return changed;
  }

  /** A task with its standard settings. */
  private CompletableFuture<RunConfig> fresh(Task task, JsonNode with) {
    RunConfig config =
        changed(
            new RunConfig(
                1, task, new Values(task.parameters(), Map.of()), NetworkPlan.STANDARD, EvolutionSettings.of(task, Map.of())),
            with);
    if (with.hasNonNull("plan")) {
      return withPlan(config, path(with, "plan"));
    }
    if (with.hasNonNull("beginWithBestOf")) {
      return session.load(named(text(with, "beginWithBestOf"))).thenCompose(item -> withBest(config, item));
    }
    if (task.modules().isEmpty()) {
      return CompletableFuture.completedFuture(config);
    }
    var done = new CompletableFuture<RunConfig>();
    session.robot(
        task, config.taskSettings(),
        robot -> {
          try {
            done.complete(
                withModules(
                    config,
                    PlanEditor.propose(ModulePlan.names(robot.sensors()), ModulePlan.names(robot.motors()), task.modules()).plan()));
          } catch (IllegalArgumentException e) {
            done.completeExceptionally(e);
          }
        },
        why -> done.completeExceptionally(new IllegalArgumentException(why)));
    return done;
  }

  private CompletableFuture<ObjectNode> experiments() {
    var done = new CompletableFuture<ObjectNode>();
    session.away(
        () -> {
          ObjectNode all = JSON.createObjectNode().put("folder", session.experiments.folder().toString());
          ArrayNode list = all.putArray("experiments");
          for (Path file : session.experiments.files()) {
            ObjectNode one = list.addObject().put("experiment", Experiments.name(file)).put("file", file.toString());
            try {
              Task task = Experiments.from(file);
              Values standard = new Values(task.parameters(), Map.of());
              ArrayNode settings = one.putArray("settings");
              task.parameters().forEach(p -> settings.add(setting(p, standard)));
            } catch (IllegalArgumentException e) {
              one.put("problem", e.getMessage());
            }
          }
          return all;
        },
        done::complete, why -> done.completeExceptionally(new IllegalArgumentException(why)));
    return done;
  }

  private CompletableFuture<ObjectNode> begin(JsonNode with) {
    var done = new CompletableFuture<ObjectNode>();
    String name = text(with, "name");
    Path robot = path(with, "robot");
    String yars = with.hasNonNull("yars") ? path(with, "yars").toString() : "";
    session.away(
        () -> session.experiments.begin(name, robot, yars),
        file -> done.complete(JSON.createObjectNode().put("file", file.toString()).put("note", "It lists all sensors and motors. Now write step and score")),
        why -> done.completeExceptionally(new IllegalArgumentException(why)));
    return done;
  }

  /** As they are now, also if they were changed during the run. */
  private static RunConfig present(RunItem item) {
    RunConfig config = item.run.config();
    return new RunConfig(
        config.seed(), config.task(), item.run.taskSettings(), config.network(), item.run.settings());
  }

  private static RunConfig changed(RunConfig config, JsonNode with) {
    Values task = config.taskSettings();
    Values evolution = config.evolution();
    for (Map.Entry<String, JsonNode> each : settings(with).entrySet()) {
      if (task.asMap().containsKey(each.getKey())) {
        task = task.with(each.getKey(), each.getValue().asText());
      } else if (evolution.asMap().containsKey(each.getKey())) {
        evolution = evolution.with(each.getKey(), each.getValue().asText());
      } else {
        throw new IllegalArgumentException("There is no setting " + each.getKey());
      }
    }
    long seed = with.hasNonNull("seed") ? with.get("seed").asLong() : config.seed();
    return new RunConfig(seed, config.task(), task, config.network(), evolution);
  }

  private CompletableFuture<RunConfig> withPlan(RunConfig config, Path file) {
    var done = new CompletableFuture<RunConfig>();
    // The robot has to say which sensors and motors it has.
    session.robot(
        config.task(), config.taskSettings(),
        robot ->
            session.away(
                () -> ModuleFiles.read(file, robot).plan(), plan -> done.complete(withModules(config, plan)),
                why -> done.completeExceptionally(new IllegalArgumentException(why))),
        why -> done.completeExceptionally(new IllegalArgumentException(why)));
    return done;
  }

  private static RunConfig withModules(RunConfig config, ModulePlan plan) {
    List<String> problems = plan.problems();
    if (!problems.isEmpty()) {
      throw new IllegalArgumentException(problems.getFirst());
    }
    var network = new NetworkPlan(config.network().transfer(), config.network().synapseMode(), null, null);
    return with(config, network.withModules(plan));
  }

  private static RunConfig with(RunConfig config, NetworkPlan network) {
    return new RunConfig(config.seed(), config.task(), config.taskSettings(), network, config.evolution());
  }

  private CompletableFuture<RunConfig> withBest(RunConfig config, RunItem item) {
    var done = new CompletableFuture<RunConfig>();
    java.util.function.Consumer<String> failed = why -> done.completeExceptionally(new IllegalArgumentException(why));
    if (item.run.config().network().modules() != null) {
      session.modulesOf(item.path, plan -> done.complete(withModules(config, plan)), failed);
      return done;
    }
    if (item.run.latest().isEmpty()) {
      throw new IllegalArgumentException(item.name + " has no generation yet");
    }
    long best = History.fittest(item.run.latest()).id();
    session.away(
        () -> item.run.genome(best),
        genome -> done.complete(with(config, NetworkPlan.from(genome).withMirror(item.run.config().network().mirror()))),
        failed);
    return done;
  }

  private CompletableFuture<ObjectNode> create(RunConfig config, JsonNode with) {
    Path folder =
        with.hasNonNull("folder") ? path(with, "folder") : with.hasNonNull("name")
            ? session.folder.resolve(simple(text(with, "name"))) : RunItem.next(session.folder);
    threads(with);
    int generations = whole(with, "generations", MORE, 1, Integer.MAX_VALUE);
    say("starts " + folder.getFileName());
    return session.create(folder.toAbsolutePath(), config, generations, session::say).thenApply(this::brief);
  }

  private static String simple(String name) {
    if (!name.matches("[\\w][\\w. -]*")) {
      throw new IllegalArgumentException("A name can have letters, digits, spaces, dots, - and _. Not: " + name);
    }
    return name;
  }

  private ObjectNode fill(RunConfig config) {
    session.like(config);
    say("filled in a new experiment");
    return JSON.createObjectNode().put("filledIn", true).put("note", "Someone has to press Start in the window");
  }

  private ObjectNode goOn(RunItem item, JsonNode with) {
    if (item.run.elsewhere()) {
      throw new IllegalArgumentException("Another program evolves " + item.name);
    }
    if (item.run.state() == RunController.State.STOPPING) {
      throw new IllegalArgumentException(item.name + " is stopping. Try again in a moment");
    }
    int now = item.run.history().generations();
    if (with.hasNonNull("until") && with.hasNonNull("generations")) {
      throw new IllegalArgumentException("Give either until or generations");
    }
    int last =
        with.hasNonNull("until")
            ? whole(with, "until", 0, now + 1, Integer.MAX_VALUE)
            : now + whole(with, "generations", item.run.until() > now ? item.run.until() - now : MORE, 1, 1_000_000);
    if (with.hasNonNull("threads") && item.run.state() != RunController.State.STOPPED
        && item.run.state() != RunController.State.FAILED) {
      throw new IllegalArgumentException("The threads can change only while the run is stopped");
    }
    threads(with);
    item.run.start(last, session.threads);
    say("continues " + item.name);
    return brief(item);
  }

  private void threads(JsonNode with) {
    session.threads = whole(with, "threads", session.threads, 1, 1000);
  }

  private ObjectNode pause(RunItem item) {
    if (item.run.state() != RunController.State.RUNNING && item.run.state() != RunController.State.PAUSING) {
      throw new IllegalArgumentException(item.name + " is not running here");
    }
    item.run.pause();
    say("pauses " + item.name);
    return brief(item).put("note", "Finishes the present generation first. Its simulators stay open until it is stopped");
  }

  private ObjectNode stop(RunItem item) {
    if (item.run.elsewhere()) {
      throw new IllegalArgumentException("Another program evolves " + item.name);
    }
    item.run.stop();
    say("stops " + item.name);
    return brief(item).put("note", "Every complete generation is in the folder, and it can continue from there");
  }

  private ObjectNode change(RunItem item, JsonNode with) {
    Map<String, JsonNode> wanted = settings(with);
    if (wanted.isEmpty()) {
      throw new IllegalArgumentException("settings is empty");
    }
    Values before = item.run.settings();
    Values values = before;
    Values taskBefore = item.run.taskSettings();
    Values ofTask = taskBefore;
    List<String> changeable = item.run.config().task().changeable().stream().map(Parameter::name).toList();
    ObjectNode changed = JSON.createObjectNode();
    for (Map.Entry<String, JsonNode> each : wanted.entrySet()) {
      String name = each.getKey();
      if (changeable.contains(name)) {
        ofTask = ofTask.with(name, each.getValue().asText());
        changed.put(name, taskBefore.text(name) + " -> " + ofTask.text(name));
      } else if (before.asMap().containsKey(name)) {
        values = values.with(name, each.getValue().asText());
        changed.put(name, before.text(name) + " -> " + values.text(name));
      } else {
        throw new IllegalArgumentException(
            taskBefore.asMap().containsKey(name)
                ? name + " decides on the sensors and motors, so it cannot change during a run"
                : "There is no setting " + name);
      }
    }
    item.run.change(values);
    item.run.changeTask(ofTask);
    session.showSettings.run();
    say("changed " + String.join(", ", wanted.keySet()));
    ObjectNode all = JSON.createObjectNode();
    all.put("run", item.name).set("changed", changed);
    return all.put("note", "From the next generation on");
  }

  // The window

  private CompletableFuture<ObjectNode> show(JsonNode with) {
    Session.Mode mode;
    try {
      mode = Session.Mode.valueOf(text(with, "view").toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("view is one of evolve, run, analyse", e);
    }
    return selected(with).thenApply(
        item -> {
          if (with.hasNonNull("individual")) {
            long id = with.get("individual").asLong();
            session.pick(
                item.run.latest().stream().filter(e -> e.id() == id).findFirst().orElseThrow(
                    () -> new IllegalArgumentException("Individual " + id + " is not in the latest generation")));
          } else {
            session.follow.set(true);
          }
          if (mode == Session.Mode.EVOLVE) {
            session.mode.set(mode);
            if (with.hasNonNull("picture")) {
              session.showPicture.accept(text(with, "picture"));
            }
          } else {
            session.openPick(mode);
          }
          return JSON.createObjectNode().put("view", mode.label).put("run", item.name);
        });
  }

  private CompletableFuture<ObjectNode> save(RunItem item, JsonNode with) {
    Path file = path(with, "file");
    if (Files.exists(file)) {
      throw new IllegalArgumentException(file + " exists already");
    }
    if (!with.hasNonNull("individual") && item.run.latest().isEmpty()) {
      throw new IllegalArgumentException(item.name + " has no generation yet");
    }
    long id = with.hasNonNull("individual") ? with.get("individual").asLong() : History.fittest(item.run.latest()).id();
    return away(
        () -> {
          Genome genome = item.run.genome(id);
          NetworkFiles.write(genome, file);
          return JSON.createObjectNode().put("individual", id).put("file", file.toString());
        });
  }

  private CompletableFuture<ObjectNode> picture() {
    BufferedImage image = picture.get();
    return away(
        () -> {
          var out = new ByteArrayOutputStream();
          if (!ImageIO.write(image, "png", out)) {
            throw new IOException("no PNG");
          }
          return JSON.createObjectNode().put("png", Base64.getEncoder().encodeToString(out.toByteArray()));
        });
  }

  private CompletableFuture<ObjectNode> away(java.util.concurrent.Callable<ObjectNode> work) {
    var done = new CompletableFuture<ObjectNode>();
    session.away(work, done::complete, why -> done.completeExceptionally(new IllegalArgumentException(why)));
    return done;
  }

  private void say(String text) {
    session.say("Remote control: " + text);
  }

  // Reading what was asked

  /** The named run or else the selected one, opened but not selected. */
  private CompletableFuture<RunItem> run(JsonNode with) {
    return session.load(wanted(with));
  }

  /** The same, but selected, so that a person sees what happens. */
  private CompletableFuture<RunItem> selected(JsonNode with) {
    RunItem item = wanted(with);
    return item == session.item.get() && item.run != null && !session.setup.get()
        ? CompletableFuture.completedFuture(item)
        : session.select(item);
  }

  private RunItem wanted(JsonNode with) {
    if (with.hasNonNull("run")) {
      return named(text(with, "run"));
    }
    if (session.item.get() == null) {
      throw new IllegalArgumentException("No run is selected");
    }
    return session.item.get();
  }

  private RunItem named(String name) {
    return session.items.stream()
        .filter(i -> i.name.equals(name) || i.path.toString().equals(name) || i.path.getFileName().toString().equals(name))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("There is no run " + name + " in the list"));
  }

  private static Map<String, JsonNode> settings(JsonNode with) {
    var all = new LinkedHashMap<String, JsonNode>();
    with.path("settings").properties().forEach(e -> all.put(e.getKey(), e.getValue()));
    return all;
  }

  private static String text(JsonNode with, String name) {
    String text = with.path(name).asText("").strip();
    if (text.isEmpty()) {
      throw new IllegalArgumentException(name + " is missing");
    }
    return text;
  }

  private static Path path(JsonNode with, String name) {
    Path path = Path.of(text(with, name));
    if (!path.isAbsolute()) {
      throw new IllegalArgumentException(name + " needs a full path, not " + path);
    }
    return path;
  }

  private static int whole(JsonNode with, String name, int standard, int from, int to) {
    if (!with.hasNonNull(name)) {
      return standard;
    }
    JsonNode value = with.get(name);
    if (!value.canConvertToExactIntegral() || !value.canConvertToInt() || value.asInt() < from || value.asInt() > to) {
      throw new IllegalArgumentException(
          name + " must be a whole number from " + from + (to == Integer.MAX_VALUE ? " on" : " to " + to));
    }
    return value.asInt();
  }
}
