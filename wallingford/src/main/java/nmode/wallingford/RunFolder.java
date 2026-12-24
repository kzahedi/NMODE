package nmode.wallingford;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import nmode.cholsey.Genome;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import nmode.donnington.Experiments;
import nmode.donnington.Task;
import nmode.donnington.Values;
import nmode.reading.FileFormatException;
import nmode.reading.NetworkJson;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

/**
 * A run on disk:
 *
 * <ul>
 *   <li>{@code config.json}: the {@link RunConfig}
 *   <li>{@code generations.csv}: one line per generation
 *   <li>{@code individuals.csv}: one line for everyone in every generation, for the lineage plot
 *   <li>{@code networks.jsonl}: the network of everyone who had offspring or stayed, one per line
 *   <li>{@code best.json}: the network with the highest fitness of the latest generation
 *   <li>{@code checkpoint.json}: where to go on
 *   <li>{@code lock}: always empty. The operating system marks it while a program evolves the run
 * </ul>
 *
 * <p>There are no times or machine names in the files, so equal runs give equal files.
 *
 * <p>Only one program at a time can evolve a run: from {@link #create} or {@link #resume} until {@link #close}. Reading
 * is always possible.
 */
public final class RunFolder implements AutoCloseable {
  static final String GENERATIONS =
      "generation,evaluated,bestFitness,meanFitness,deviation,bestAfterCosts,bestId,bestHidden,bestSynapses,"
          + "meanHidden,meanSynapses";
  static final String INDIVIDUALS = "generation,id,parent,born,fitness,afterCosts,offspring,hidden,synapses";
  /** More columns. Older runs do not have them, and do not get them. */
  private static final String MORE = ",mate,origin,traits";

  private static final ObjectMapper JSON = new ObjectMapper();

  /** One line of {@code individuals.csv}. */
  public record Entry(
      int generation,
      long id,
      long parent,
      int born,
      double fitness,
      double afterCosts,
      int offspring,
      int hidden,
      int synapses,
      long mate,
      int origin,
      List<Double> traits) {
    /** With one parent, and without traits. */
    public Entry(
        int generation, long id, long parent, int born, double fitness, double afterCosts, int offspring, int hidden,
        int synapses) {
      this(generation, id, parent, born, fitness, afterCosts, offspring, hidden, synapses, -1, 0, List.of());
    }

    public static Entry of(int generation, Individual i) {
      return new Entry(
          generation,
          i.id(),
          i.parent(),
          i.born(),
          i.fitness(),
          i.afterCosts(),
          i.offspring(),
          i.hidden(),
          i.genome().synapses().size(),
          i.mate(),
          i.origin(),
          i.traits());
    }
  }

  private final Path folder;
  private final Function<String, Task> tasks;
  /** Open while this program evolves the run. */
  private FileChannel lock;

  private RunFolder(Path folder, Function<String, Task> tasks) {
    this.folder = folder;
    this.tasks = tasks;
  }

  /** Makes a new folder. It must not hold a run already. */
  public static RunFolder create(Path folder, RunConfig config, Function<String, Task> tasks) throws IOException {
    checkEmpty(folder);
    Files.createDirectories(folder);
    var run = new RunFolder(folder, tasks);
    run.lock();
    try {
      checkEmpty(folder); // Another program may have been faster.
      Files.writeString(folder.resolve("generations.csv"), GENERATIONS + "\n");
      Files.writeString(folder.resolve("individuals.csv"), INDIVIDUALS + MORE + "\n");
      Files.writeString(folder.resolve("networks.jsonl"), "");
      run.writeConfig(config);
      return run;
    } catch (IOException | RuntimeException e) {
      run.close();
      throw e;
    }
  }

  private static void checkEmpty(Path folder) throws IOException {
    if (Files.exists(folder.resolve("config.json"))) {
      throw new IOException(folder + " already holds a run");
    }
  }

  /**
   * The operating system ends the lock together with the program, so a crash leaves nothing that blocks. The file stays,
   * because removing it could take the lock from a program that has just opened it.
   */
  private void lock() throws IOException {
    if (lock != null) {
      return;
    }
    FileChannel channel =
        FileChannel.open(folder.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    boolean mine;
    try {
      mine = channel.tryLock() != null;
    } catch (OverlappingFileLockException e) {
      mine = false; // Used by this program itself.
    } catch (IOException e) {
      mine = true; // Some network drives have no locks. Better without one than not at all.
    }
    if (!mine) {
      channel.close();
      throw new IOException(folder + " is in use: another NMODE evolves this run");
    }
    lock = channel;
  }

  /** Whether another program evolves this run at the moment. Only for a folder that is not evolved here. */
  public boolean inUse() {
    if (lock != null) {
      return false;
    }
    try (FileChannel channel = FileChannel.open(folder.resolve("lock"), StandardOpenOption.WRITE)) {
      return channel.tryLock() == null; // Closing the channel gives the lock back.
    } catch (OverlappingFileLockException e) {
      return true;
    } catch (IOException e) {
      return false; // Never evolved, or a drive without locks.
    }
  }

  /** Lets other programs go on with this run. Reading and {@link #resume} are still possible. */
  @Override
  public void close() throws IOException {
    if (lock != null) {
      lock.close();
      lock = null;
    }
  }

  /** @param tasks finds a task by its name, usually {@code Tasks::named} */
  public static RunFolder open(Path folder, Function<String, Task> tasks) throws IOException {
    if (!Files.exists(folder.resolve("config.json"))) {
      throw new IOException(folder + " holds no run: config.json is missing");
    }
    return new RunFolder(folder, tasks);
  }

  public Path path() {
    return folder;
  }

  /** Adds a generation. The checkpoint comes last, so after a crash the run goes on from the generation before. */
  public void append(Generation generation, Evolution evolution) throws IOException {
    int number = generation.number();
    append("generations.csv", List.of(line(generation)));
    boolean more = hasMore();
    append("individuals.csv", generation.individuals().stream().map(i -> line(Entry.of(number, i), more)).toList());
    var networks = new ArrayList<String>();
    for (Individual i : evolution.state().survivors()) {
      if (i.born() == number) {
        networks.add(network(i.id(), i.body()));
      }
    }
    append("networks.jsonl", networks);
    NetworkJson.write(generation.fittest().genome(), folder.resolve("best.json"));
    writeConfig(evolution.config());
    writeCheckpoint(evolution.state());
  }

  private void append(String file, List<String> lines) throws IOException {
    try (BufferedWriter out = Files.newBufferedWriter(folder.resolve(file), StandardOpenOption.APPEND)) {
      for (String line : lines) {
        out.write(line);
        out.write('\n');
      }
    }
  }

  private static String line(Generation g) {
    Individual best = g.fittest();
    return join(
        g.number(),
        g.individuals().size(),
        best.fitness(),
        g.mean(Individual::fitness),
        g.deviation(),
        g.individuals().getFirst().afterCosts(),
        best.id(),
        best.hidden(),
        best.genome().synapses().size(),
        g.mean(Individual::hidden),
        g.mean(i -> i.genome().synapses().size()));
  }

  private boolean hasMore() throws IOException {
    try (var in = Files.newBufferedReader(folder.resolve("individuals.csv"))) {
      return (INDIVIDUALS + MORE).equals(in.readLine());
    }
  }

  private static String line(Entry e, boolean more) {
    String line =
        join(
            e.generation(), e.id(), e.parent(), e.born(), e.fitness(), e.afterCosts(), e.offspring(), e.hidden(),
            e.synapses());
    return more
        ? line + "," + join(e.mate(), e.origin(), e.traits().stream().map(String::valueOf).collect(Collectors.joining(";")))
        : line;
  }

  private static String join(Object... values) {
    var line = new StringBuilder();
    for (Object value : values) {
      line.append(line.isEmpty() ? "" : ",").append(value);
    }
    return line.toString();
  }

  private static String network(long id, Body body) throws JsonProcessingException {
    ObjectNode node = JSON.createObjectNode();
    node.put("id", id);
    write(node, body);
    return JSON.writeValueAsString(node);
  }

  private static void write(ObjectNode node, Body body) {
    node.set("network", NetworkJson.toNode(body.genome()));
    if (body.modules() != null) {
      node.set("modules", ModulesJson.toNode(body.modules()));
    }
  }

  private static Body body(JsonNode node) {
    return new Body(
        NetworkJson.fromNode(node.path("network")),
        node.hasNonNull("modules") ? ModulesJson.modules(node.get("modules")) : null);
  }

  /** Everyone in every finished generation. For long runs {@link #forEachIndividual} needs less memory. */
  public List<Entry> individuals() throws IOException {
    var all = new ArrayList<Entry>();
    forEachIndividual(all::add);
    return all;
  }

  /** Reads everyone in every finished generation, one after the other, for example to draw the lineage plot. */
  public void forEachIndividual(Consumer<Entry> each) throws IOException {
    readIndividuals(
        entry -> {
          each.accept(entry);
          return true;
        });
  }

  /** Reads until {@code goOn} says no. What a crash left behind the checkpoint does not count, as in {@link #resume}. */
  private void readIndividuals(Predicate<Entry> goOn) throws IOException {
    Path checkpoint = folder.resolve("checkpoint.json");
    int last = Files.exists(checkpoint) ? JSON.readTree(Files.readString(checkpoint)).path("generation").asInt() : 0;
    try (var in = Files.newBufferedReader(folder.resolve("individuals.csv"))) {
      in.readLine();
      for (String line = in.readLine(); line != null; line = in.readLine()) {
        int comma = line.indexOf(',');
        if (comma < 0 || Integer.parseInt(line.substring(0, comma)) > last) {
          return;
        }
        if (!goOn.test(entry(line))) {
          return;
        }
      }
    }
  }

  private static Entry entry(String line) {
    String[] v = line.split(",");
    return new Entry(
        Integer.parseInt(v[0]),
        Long.parseLong(v[1]),
        Long.parseLong(v[2]),
        Integer.parseInt(v[3]),
        Double.parseDouble(v[4]),
        Double.parseDouble(v[5]),
        Integer.parseInt(v[6]),
        Integer.parseInt(v[7]),
        Integer.parseInt(v[8]),
        v.length > 9 ? Long.parseLong(v[9]) : -1,
        v.length > 10 ? Integer.parseInt(v[10]) : 0,
        v.length > 11 ? Arrays.stream(v[11].split(";")).map(Double::valueOf).toList() : List.of());
  }

  /**
   * The network of anyone in the run. Those without offspring are not in the files; they are made again from their
   * parent, with the same random numbers as in the run.
   */
  public Genome genome(long id) throws IOException {
    return body(id).genome();
  }

  /** What the network of anyone in the run was put together from, or null if the run has no modules. */
  public Modules modules(long id) throws IOException {
    return body(id).modules();
  }

  /** The plan of the run with the networks of the best individual in the latest generation. */
  public ModulePlan bestModules() throws IOException {
    ModulePlan plan = config().network().modules();
    if (plan == null) {
      throw new IOException(folder.getFileName() + " has no modules");
    }
    var best = new ArrayList<Entry>(List.of());
    forEachIndividual(
        e -> {
          if (best.isEmpty() || e.generation() > best.getFirst().generation()
              || Double.compare(rank(e), rank(best.getFirst())) > 0) {
            best.clear();
            best.add(e);
          }
        });
    return best.isEmpty()
        ? plan
        : modules(best.getFirst().id()).now(plan);
  }

  private static double rank(Entry e) {
    return Double.isFinite(e.fitness()) ? e.fitness() : Double.NEGATIVE_INFINITY;
  }

  private Body body(long id) throws IOException {
    if (id == 0) {
      return first();
    }
    var found = new ArrayList<Entry>();
    readIndividuals(e -> e.id() != id || !found.add(e));
    if (found.isEmpty()) {
      throw new IllegalArgumentException("There is no individual " + id + " in " + folder);
    }
    long parent = found.getFirst().parent();
    long mate = found.getFirst().mate();
    Map<Long, Body> saved = networks(LongStream.of(id, parent, mate).filter(i -> i > 0).distinct().boxed().toList());
    if (saved.containsKey(id)) {
      return saved.get(id);
    }
    Body from = parent == 0 ? first() : saved.get(parent);
    Body other = mate == 0 ? first() : saved.get(mate);
    if (from == null || mate >= 0 && other == null) {
      throw new IOException("networks.jsonl in " + folder + " lacks individual " + (from == null ? parent : mate));
    }
    RunConfig config = config();
    return Evolution.child(config, config.evolutionAt(found.getFirst().born()), from, other, id).body();
  }

  private Body first() throws IOException {
    RunConfig config = config();
    try (var environment = config.task().create(config.taskSettings())) {
      return config.network().first(environment.spec(), config.evolutionAt(1));
    }
  }

  private Map<Long, Body> networks(List<Long> ids) throws IOException {
    var found = new HashMap<Long, Body>();
    try (var lines = Files.lines(folder.resolve("networks.jsonl"))) {
      for (var i = lines.iterator(); i.hasNext() && found.size() < ids.size(); ) {
        String line = i.next();
        // Reading only the wanted lines makes this fast enough for clicking through a large run.
        for (long id : ids) {
          if (line.startsWith("{\"id\":" + id + ",")) {
            found.put(id, body(JSON.readTree(line)));
          }
        }
      }
    }
    return found;
  }

  public RunConfig config() throws IOException {
    Path file = folder.resolve("config.json");
    return readConfig(Files.readString(file), file.toString(), tasks);
  }

  private void writeConfig(RunConfig config) throws IOException {
    replace("config.json", configText(config));
  }

  /** The configuration as JSON, for a file that a person can edit and start from. */
  public static String configText(RunConfig config) {
    ObjectNode root = JSON.createObjectNode();
    root.put("format", "nmode-run");
    root.put("version", 1);
    root.put("seed", config.seed());
    ObjectNode task = root.putObject("task");
    task.put("name", config.task().name());
    if (config.task().source() != null) {
      // In lines, so that a person can read it here.
      ArrayNode source = task.putArray("source");
      config.task().source().lines().forEach(source::add);
    }
    task.set("settings", settings(config.taskSettings()));
    ObjectNode network = root.putObject("network");
    if (config.network().start() == null) {
      network.put("transfer", config.network().transfer().name().toLowerCase(Locale.ROOT));
      network.put("synapseMode", config.network().synapseMode().name().toLowerCase(Locale.ROOT));
      network.put("learningRule", config.network().learningRule());
    } else {
      network.set("start", NetworkJson.toNode(config.network().start()));
    }
    if (config.network().mirror() != null) {
      ObjectNode mirror = network.putObject("mirror");
      write(mirror.putArray("inputs"), config.network().mirror().inputs());
      write(mirror.putArray("outputs"), config.network().mirror().outputs());
    }
    if (config.network().modules() != null) {
      network.set("modules", ModulesJson.toNode(config.network().modules()));
    }
    root.set("evolution", settings(config.evolution()));
    ArrayNode changes = root.putArray("changes");
    for (RunConfig.Change change : config.changes()) {
      ObjectNode node = changes.addObject();
      node.put("fromGeneration", change.fromGeneration());
      if (change.task() != null) {
        node.set("task", settings(change.task()));
      }
      node.set("evolution", settings(change.evolution()));
    }
    try {
      return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * Reads a configuration. Only the task is needed; everything else has a standard value.
   *
   * @param where for messages, usually the name of the file
   */
  public static RunConfig readConfig(String text, String where, Function<String, Task> tasks) throws IOException {
    try {
      JsonNode root = JSON.readTree(text);
      String format = root.path("format").asText();
      // The second one is from the days when this program was called ISEE. The contents are the same.
      if (!format.equals("nmode-run") && !format.equals("isee-run")) {
        throw new IllegalArgumentException("\"format\" is not \"nmode-run\"");
      }
      if (root.path("version").asInt() != 1) {
        throw new IllegalArgumentException("version " + root.path("version") + " is unknown to this program");
      }
      onlyKnown(root, List.of("format", "version", "seed", "task", "network", "evolution", "changes"));
      JsonNode taskNode = root.path("task");
      if (!taskNode.path("name").isTextual()) {
        throw new IllegalArgumentException("task.name is missing");
      }
      String name = taskNode.path("name").asText();
      Task task = taskNode.has("source") ? Experiments.saved(name, source(taskNode)) : tasks.apply(name);
      var changes = new ArrayList<RunConfig.Change>();
      for (JsonNode change : root.path("changes")) {
        changes.add(
            new RunConfig.Change(
                change.path("fromGeneration").asInt(),
                change.hasNonNull("task") ? new Values(task.parameters(), map(change.get("task"))) : null,
                EvolutionSettings.of(task, map(change.path("evolution")))));
      }
      return new RunConfig(
          root.path("seed").asLong(1),
          task,
          new Values(task.parameters(), map(taskNode.path("settings"))),
          plan(root.path("network")),
          EvolutionSettings.of(task, map(root.path("evolution"))),
          changes);
    } catch (JsonProcessingException e) {
      throw new IOException(
          "%s, line %d: %s".formatted(where, e.getLocation() == null ? 0 : e.getLocation().getLineNr(),
              e.getOriginalMessage()), e);
    } catch (IllegalArgumentException | FileFormatException e) {
      throw new IOException(where + ": " + e.getMessage(), e);
    }
  }

  private static String source(JsonNode task) {
    var text = new StringBuilder();
    task.get("source").forEach(line -> text.append(line.asText()).append('\n'));
    return text.toString();
  }

  /** The text of the experiment in this configuration, or null if it has none. */
  public static String source(Path folder) throws IOException {
    JsonNode task = JSON.readTree(Files.readString(folder.resolve("config.json"))).path("task");
    return task.has("source") ? source(task) : null;
  }

  private static void write(ArrayNode array, List<Mirror.Pair> pairs) {
    pairs.forEach(p -> array.addArray().add(p.one()).add(p.other()));
  }

  private static List<Mirror.Pair> pairs(JsonNode array) {
    var pairs = new ArrayList<Mirror.Pair>();
    for (JsonNode pair : array) {
      if (pair.size() != 2 || !pair.get(0).isInt() || !pair.get(1).isInt()) {
        throw new IllegalArgumentException("mirror: %s is not a pair of whole numbers".formatted(pair));
      }
      pairs.add(new Mirror.Pair(pair.get(0).asInt(), pair.get(1).asInt()));
    }
    return pairs;
  }

  private static NetworkPlan plan(JsonNode node) throws IOException {
    onlyKnown(node, List.of("transfer", "synapseMode", "learningRule", "start", "mirror", "modules"));
    NetworkPlan plan = planWithoutMirror(node);
    if (node.hasNonNull("modules")) {
      plan = plan.withModules(ModulesJson.plan(node.get("modules")));
    }
    if (!node.hasNonNull("mirror")) {
      return plan;
    }
    JsonNode mirror = node.get("mirror");
    onlyKnown(mirror, List.of("inputs", "outputs"));
    return plan.withMirror(new Mirror(pairs(mirror.path("inputs")), pairs(mirror.path("outputs"))));
  }

  private static NetworkPlan planWithoutMirror(JsonNode node) throws IOException {
    if (node.hasNonNull("start")) {
      return NetworkPlan.from(NetworkJson.fromNode(node.get("start")));
    }
    return new NetworkPlan(
        Transfer.valueOf(node.path("transfer").asText("tanh").toUpperCase(Locale.ROOT)),
        SynapseMode.valueOf(node.path("synapseMode").asText("conventional").toUpperCase(Locale.ROOT)),
        node.hasNonNull("learningRule") ? node.get("learningRule").asText() : null,
        null);
  }

  private static void onlyKnown(JsonNode node, List<String> names) {
    for (var i = node.fieldNames(); i.hasNext(); ) {
      String name = i.next();
      if (!names.contains(name)) {
        throw new IllegalArgumentException("unknown entry \"%s\", known are %s".formatted(name, names));
      }
    }
  }

  private static ObjectNode settings(Values values) {
    ObjectNode node = JSON.createObjectNode();
    for (var parameter : values.parameters()) {
      String name = parameter.name();
      // With a result, so that the compiler complains if a kind is missing.
      node =
          switch (parameter.kind()) {
            case NUMBER -> node.put(name, values.number(name));
            case WHOLE -> node.put(name, values.whole(name));
            case SWITCH -> node.put(name, values.on(name));
            case TEXT, FILE, MEASURES -> node.put(name, values.text(name));
          };
    }
    return node;
  }

  private static Map<String, String> map(JsonNode node) {
    var map = new LinkedHashMap<String, String>();
    for (var entry : node.properties()) {
      map.put(entry.getKey(), entry.getValue().asText());
    }
    return map;
  }

  private void writeCheckpoint(Evolution.State state) throws IOException {
    ObjectNode root = JSON.createObjectNode();
    root.put("format", "nmode-checkpoint");
    root.put("version", 1);
    root.put("generation", state.generation());
    root.put("nextId", state.nextId());
    ArrayNode survivors = root.putArray("survivors");
    for (Individual i : state.survivors()) {
      ObjectNode node = survivors.addObject();
      node.put("id", i.id());
      node.put("parent", i.parent());
      node.put("mate", i.mate());
      node.put("origin", i.origin());
      node.put("born", i.born());
      // As text, because JSON has no word for "not a number".
      node.put("fitness", Double.toString(i.fitness()));
      node.put("afterCosts", Double.toString(i.afterCosts()));
      node.put("offspring", i.offspring());
      write(node, i.body());
    }
    replace("checkpoint.json", JSON.writeValueAsString(root) + "\n");
  }

  /** Goes on where the run stopped. Lines of generations after the checkpoint are removed first. */
  public Evolution resume(int threads) throws IOException {
    lock();
    try {
      return goOn(threads);
    } catch (IOException | RuntimeException e) {
      close();
      throw e;
    }
  }

  private Evolution goOn(int threads) throws IOException {
    Path file = folder.resolve("checkpoint.json");
    if (!Files.exists(file)) {
      cut("generations.csv", 0);
      cut("individuals.csv", 0);
      Files.writeString(folder.resolve("networks.jsonl"), "");
      return new Evolution(config(), threads);
    }
    JsonNode root = JSON.readTree(Files.readString(file));
    var survivors = new ArrayList<Individual>();
    for (JsonNode node : root.path("survivors")) {
      Body body = body(node);
      survivors.add(
          new Individual(
              node.path("id").asLong(),
              node.path("parent").asLong(),
              node.path("mate").asLong(-1),
              node.path("born").asInt(),
              node.path("origin").asInt(),
              body.genome(),
              body.modules(),
              Double.parseDouble(node.path("fitness").asText()),
              Double.parseDouble(node.path("afterCosts").asText()),
              List.of(), // Every trial gives new ones.
              node.path("offspring").asInt()));
    }
    var state = new Evolution.State(root.path("generation").asInt(), root.path("nextId").asLong(), survivors);
    cut("generations.csv", state.generation());
    cut("individuals.csv", state.generation());
    cutNetworks(state.nextId());
    return new Evolution(config(), state, threads);
  }

  private void cut(String file, int lastGeneration) throws IOException {
    keep(
        file,
        line -> {
          String first = line.substring(0, Math.max(0, line.indexOf(',')));
          return first.equals("generation") || !first.isEmpty() && Integer.parseInt(first) <= lastGeneration;
        });
  }

  private void cutNetworks(long nextId) throws IOException {
    // A crash can leave half a line at the end.
    keep(
        "networks.jsonl",
        line ->
            line.endsWith("}") && Long.parseLong(line.substring("{\"id\":".length(), line.indexOf(','))) < nextId);
  }

  /** Removes all other lines. Reads and writes one at a time, because the files of a long run are large. */
  private void keep(String name, Predicate<String> wanted) throws IOException {
    Path temporary = folder.resolve(name + ".new");
    try (var in = Files.newBufferedReader(folder.resolve(name));
        var out = Files.newBufferedWriter(temporary)) {
      for (String line = in.readLine(); line != null; line = in.readLine()) {
        if (wanted.test(line)) {
          out.write(line);
          out.write('\n');
        }
      }
    }
    swap(temporary, name);
  }

  /** Writes beside the file and then swaps, so that a crash leaves the old or the new one, never half of it. */
  private void replace(String name, String text) throws IOException {
    Path temporary = folder.resolve(name + ".new");
    Files.writeString(temporary, text, StandardCharsets.UTF_8);
    swap(temporary, name);
  }

  private void swap(Path temporary, String name) throws IOException {
    Path target = folder.resolve(name);
    try {
      Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException e) {
      Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }
}
