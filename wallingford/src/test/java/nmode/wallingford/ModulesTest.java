package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import nmode.donnington.Channel;
import nmode.donnington.Spec;
import nmode.donnington.Values;
import nmode.reading.NmodeXml;
import nmode.wallingford.ModulePlan.Connection;
import nmode.wallingford.ModulePlan.Design;
import nmode.wallingford.ModulePlan.Freedom;
import nmode.wallingford.ModulePlan.Place;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModulesTest {
  private static final Spec ROBOT =
      new Spec(
          channels("left angle", "left foot", "right angle", "right foot", "tail angle", "light", "spare"),
          channels("left hip", "left knee", "right hip", "right knee", "tail"));

  private static List<Channel> channels(String... names) {
    return Stream.of(names).map(n -> new Channel(n, -1, 1)).toList();
  }

  /** Two equal legs and a tail. A coupling connects the legs, and the left leg is also connected to the tail. */
  private static ModulePlan plan(Freedom freedom, boolean evolveLegs) {
    return new ModulePlan(
        ModulePlan.names(ROBOT.sensors()), ModulePlan.names(ROBOT.motors()),
        List.of(
            new Design("leg", false, evolveLegs, true, null), new Design("tail", false, true, true, null),
            new Design("rhythm", true, true, true, null)),
        List.of(
            new Place("left", 0, List.of(0, 1), List.of(0, 1), false, 0, 0),
            new Place("right", 0, List.of(2, 3), List.of(2, 3), true, 1, 0),
            new Place("tail", 1, List.of(4), List.of(4), false, 0, 1),
            new Place("middle", 2, List.of(5), List.of(), false, 0, 0)),
        List.of(new Connection(3, 0, 1, 1), new Connection(1, 3, 1, 1), new Connection(0, 2, 2, 1)),
        freedom);
  }

  private static final ModulePlan PLAN = plan(Freedom.STANDARD, true);

  private static ModuleChanges changes(ModulePlan plan, Map<String, String> more, RandomGenerator random) {
    var settings = new HashMap<>(Map.of("connectivity", "0.5", "newSynapse", "0.3", "newNeuron", "0.2"));
    settings.putAll(more);
    Values values = EvolutionSettings.of(settings);
    return new ModuleChanges(plan, new Mutation(values), values, random);
  }

  private static Modules grown(ModulePlan plan, long seed) {
    var random = new SplittableRandom(seed);
    Modules modules = NetworkPlan.STANDARD.withModules(plan).first(ROBOT, EvolutionSettings.standard()).modules();
    var changes = changes(plan, Map.of(), random);
    for (int i = 0; i < 25; i++) {
      modules = changes.mutate(modules);
    }
    return modules;
  }

  @Test
  void putsTheModulesTogether() {
    Genome empty = NetworkPlan.STANDARD.withModules(PLAN).first(ROBOT, EvolutionSettings.standard()).genome();
    assertEquals(7, empty.count(NeuronType.INPUT));
    assertEquals(5, empty.count(NeuronType.OUTPUT));
    // The legs have 2 signals in and 3 out, because the left one needs so many. The tail has 2 and 1.
    assertEquals(5 + 5 + 3, empty.count(NeuronType.HIDDEN));
    assertEquals(0, empty.synapses().size());
  }

  @Test
  void bothPlacesOfADesignWorkInTheSameWay() {
    for (int seed = 0; seed < 20; seed++) {
      Modules modules = grown(PLAN, seed);
      // Without signals from outside, the same sensor values must give the same movements.
      Genome genome =
          new Modules(
                  modules.parts().stream()
                      .map(p -> p.design() == 0 ? p : new Modules.Part(p.id(), p.design(), 1,
                          p.network().with(p.network().neurons(), List.of())))
                      .toList(),
                  modules.uses(), PLAN.connections())
              .whole(PLAN);
      var network = new Network(genome);
      var random = new SplittableRandom(seed);
      double[] out = new double[5];
      for (int step = 0; step < 30; step++) {
        double angle = random.nextDouble(-1, 1);
        double foot = random.nextDouble(-1, 1);
        network.step(new double[] {angle, foot, angle, foot, 0, 0, 0}, out);
        assertEquals(out[0], out[2]);
        assertEquals(out[1], out[3]);
      }
      assertNotEquals(0, out[0]);
    }
  }

  @Test
  void signalsGoOnlyOverTheConnections() {
    for (int seed = 0; seed < 20; seed++) {
      Modules modules = grown(PLAN, seed);
      Genome genome = modules.whole(PLAN);
      // For every neuron the place that it belongs to; the coupling only has its light and its hidden neurons.
      var place = new HashMap<Integer, Integer>();
      int next = 12;
      for (int p = 0; p < 4; p++) {
        for (int s : PLAN.places().get(p).sensors()) {
          place.put(s, p);
        }
        for (int m : PLAN.places().get(p).motors()) {
          place.put(7 + m, p);
        }
        ModulePlan.Shape shape = PLAN.shape(modules.uses().get(p));
        int own =
            modules.parts().get(modules.uses().get(p)).network().neurons().size()
                - (shape.coupling() ? shape.fixed() : shape.firstIn());
        for (int i = 0; i < own; i++) {
          place.put(next++, p);
        }
      }
      assertEquals(genome.neurons().size(), next);
      int between = 0;
      for (SynapseGene s : genome.synapses()) {
        assertNotEquals(6, s.source(), "the spare sensor is in no module");
        int from = place.get(s.source());
        int to = place.get(s.target());
        if (from != to && from != 3 && to != 3) {
          boolean direct = Math.min(from, to) == 0 && Math.max(from, to) == 2;
          boolean overTheRhythm = from < 2 && to < 2;
          assertTrue(direct || overTheRhythm, s + " from place " + from + " to " + to);
          assertEquals(NeuronType.HIDDEN, genome.neurons().get(s.source()).type());
          assertEquals(NeuronType.HIDDEN, genome.neurons().get(s.target()).type());
          between++;
        }
      }
      assertTrue(between >= 3, "each direct signal has a synapse");
    }
  }

  @Test
  void aFinishedDesignStaysAsItIs() {
    ModulePlan plan = plan(Freedom.STANDARD, false);
    Modules modules = grown(plan, 1);
    assertEquals(0, modules.parts().get(0).network().synapses().size());
    assertTrue(modules.parts().get(1).network().synapses().size() > 0);
  }

  @Test
  void countsTheValues() {
    // Leg: (2 sensors, 2 motors, 2 in) to (2 motors, 3 out), and 7 biases. Tail: (1, 1, 2) to (1, 1) and 4 biases.
    // Rhythm: 5 neurons of the neighbours and the light to the 2 it writes to. And 3 direct weights.
    assertEquals(6 * 5 + 7 + 4 * 2 + 4 + 5 * 2 + 3, PLAN.values());
  }

  @Test
  void saysWhatIsWrongWithAPlan() {
    assertEquals(List.of(), PLAN.problems());
    problem("in no module, so it would never move", List.of(PLAN.places().get(0), PLAN.places().get(1)), List.of());
    var twice = new ArrayList<>(PLAN.places());
    twice.set(2, new Place("tail", 1, List.of(4), List.of(3), false, 0, 0));
    problem("\"right knee\" is in two places", twice, List.of());
    var fewer = new ArrayList<>(PLAN.places());
    fewer.set(1, new Place("right", 0, List.of(2), List.of(2, 3), false, 0, 0));
    problem("share the design \"leg\"", fewer, List.of());
    problem("are connected twice", PLAN.places(), List.of(new Connection(0, 1, 1, 1), new Connection(1, 0, 1, 1)));
    problem("two different places", PLAN.places(), List.of(new Connection(1, 1, 1, 1)));
    assertEquals(List.of("There is no module yet"), with(List.of(), List.of()).problems());
    var other = new Spec(ROBOT.sensors(), channels("a", "b", "c", "d", "e"));
    var plan = NetworkPlan.STANDARD.withModules(PLAN);
    assertTrue(
        assertThrows(IllegalArgumentException.class, () -> plan.first(other, EvolutionSettings.standard()))
            .getMessage()
            .contains("another robot"));
  }

  private static ModulePlan with(List<Place> places, List<Connection> connections) {
    return new ModulePlan(PLAN.sensors(), PLAN.motors(), PLAN.designs(), places, connections, PLAN.freedom());
  }

  private static void problem(String expected, List<Place> places, List<Connection> connections) {
    List<String> found = with(places, connections).problems();
    assertTrue(found.stream().anyMatch(p -> p.contains(expected)), found.toString());
  }

  @Test
  void filesKeepEverything() throws IOException {
    Modules modules = grown(PLAN, 5);
    assertEquals(modules, ModulesJson.modules(ModulesJson.toNode(modules)));
    ModulePlan plan = modules.now(PLAN);
    assertEquals(List.of(), plan.problems());
    assertEquals(plan, ModuleFiles.plan(ModuleFiles.text(plan)));
    assertEquals(
        "modules: there is no motor \"tial\". There are " + plan.motors(),
        assertThrows(
                IllegalArgumentException.class,
                () -> ModuleFiles.plan(ModuleFiles.text(plan).replaceFirst("\"motors\" : \\[ \"tail\" ]", "\"motors\" : [ \"tial\" ]")))
            .getMessage());
  }

  private static Spec spec() {
    var task = new Follow();
    return task.create(new Values(task.parameters(), Map.of())).spec();
  }

  /** The follow task has one sensor and one motor. */
  private static RunConfig run() {
    return run(Map.of());
  }

  private static RunConfig run(Map<String, String> more) {
    var settings = new HashMap<>(Map.of("populationSize", "12", "newNeuron", "0.2", "connectivity", "0.5"));
    settings.putAll(more);
    var plan =
        new ModulePlan(
            ModulePlan.names(spec().sensors()),
            ModulePlan.names(spec().motors()),
            List.of(new Design("all", false, true, true, null)),
            List.of(new Place("all", 0, List.of(0), List.of(0), false, 0, 0)), List.of(), Freedom.STANDARD);
    var task = new Follow();
    return new RunConfig(
        3, task, new Values(task.parameters(), Map.of()),
        NetworkPlan.STANDARD.withModules(plan),
        EvolutionSettings.of(settings));
  }

  private static final Map<String, String> DIVERSE = Map.of("ways", "4", "youth", "3", "newcomers", "2", "crossover", "0.5");

  @Test
  void aStoppedRunGoesOnAsIfNothingHadHappened(@TempDir Path folder) throws Exception {
    goesOn(folder.resolve("plain"), run());
    goesOn(folder.resolve("diverse"), run(DIVERSE));
  }

  @Test
  void newcomersAndDifferentWaysStay() throws Exception {
    try (var evolution = new Evolution(run(DIVERSE), 2)) {
      for (int g = 1; g <= 12; g++) {
        int number = g;
        Generation now = evolution.next();
        List<Individual> all = now.individuals();
        assertEquals(2, all.stream().filter(i -> i.born() == number && i.origin() == number && i.parent() == 0 && i.mate() < 0).count());
        var values = evolution.config().evolutionAt(g);
        var groups = new HashMap<Long, Individual>();
        for (Individual i : all) {
          assertEquals(2, i.traits().size());
          assertTrue(i.origin() <= i.born());
          groups.putIfAbsent(Evolution.group(i, g, values), i); // The best one comes first.
        }
        assertTrue(groups.containsKey(-1L));
        groups.values().forEach(i -> assertTrue(i.offspring() > 0));
      }
    }
  }

  private static void goesOn(Path folder, RunConfig config) throws Exception {
    Files.createDirectories(folder);
    try (var evolution = new Evolution(config, 2);
        var whole = RunFolder.create(folder.resolve("whole"), config, n -> new Follow())) {
      for (int i = 0; i < 6; i++) {
        whole.append(evolution.next(), evolution);
      }
    }
    try (var evolution = new Evolution(config, 3);
        var parts = RunFolder.create(folder.resolve("parts"), config, n -> new Follow())) {
      for (int i = 0; i < 3; i++) {
        parts.append(evolution.next(), evolution);
      }
    }
    try (var parts = RunFolder.open(folder.resolve("parts"), n -> new Follow());
        var evolution = parts.resume(1)) {
      for (int i = 0; i < 3; i++) {
        parts.append(evolution.next(), evolution);
      }
    }
    for (String file : List.of("config.json", "networks.jsonl", "individuals.csv", "checkpoint.json", "best.json")) {
      assertEquals(
          Files.readString(folder.resolve("whole").resolve(file)), Files.readString(folder.resolve("parts").resolve(file)),
          file);
    }
    try (var saved = RunFolder.open(folder.resolve("whole"), n -> new Follow())) {
      ModulePlan plan = saved.config().network().modules();
      for (RunFolder.Entry e : saved.individuals()) {
        Genome genome = saved.genome(e.id());
        assertEquals(genome, saved.modules(e.id()).whole(plan));
        assertEquals(e.synapses(), genome.synapses().size());
      }
      assertTrue(saved.individuals().stream().anyMatch(e -> e.mate() > 0));
      // Its best network can be the beginning of another run.
      ModulePlan best = saved.bestModules();
      assertEquals(List.of(), best.problems());
      Genome first = NetworkPlan.STANDARD.withModules(best).first(spec(), EvolutionSettings.standard()).genome();
      assertTrue(saved.individuals().stream().filter(e -> e.generation() == 6).anyMatch(e -> {
        try {
          return saved.genome(e.id()).equals(first);
        } catch (IOException x) {
          throw new java.io.UncheckedIOException(x);
        }
      }));
    }
  }

  // ---- Changes of the plan

  /** Two pairs of legs with one design, and a coupling. */
  private static ModulePlan legs(Freedom freedom) {
    var sensors = new ArrayList<String>();
    var motors = new ArrayList<String>();
    for (String leg : List.of("front left", "front right", "rear left", "rear right")) {
      sensors.add(leg + " angle");
      sensors.add(leg + " foot");
      motors.add(leg + " hip");
    }
    PlanEditor editor = PlanEditor.propose(sensors, motors, PlanEditor.Proposal.ONE);
    // One leg needs more signals than the others.
    editor.connect(editor.places().get(0), editor.places().get(2));
    editor.setFreedom(freedom);
    return editor.plan();
  }

  private static final ModulePlan LEGS = legs(Freedom.STANDARD);
  private static final Spec FOUR_LEGS =
      new Spec(channels(LEGS.sensors().toArray(String[]::new)), channels(LEGS.motors().toArray(String[]::new)));

  private static Modules walker(long seed) {
    var changes = changes(LEGS, Map.of(), new SplittableRandom(seed));
    Modules modules = NetworkPlan.STANDARD.withModules(LEGS).first(FOUR_LEGS, EvolutionSettings.standard()).modules();
    for (int i = 0; i < 12; i++) {
      modules = changes.mutate(modules);
    }
    return modules;
  }

  private static double[] movements(Genome genome) {
    var network = new Network(genome);
    var random = new SplittableRandom(1);
    double[] all = new double[4 * 60];
    double[] out = new double[4];
    for (int step = 0; step < 60; step++) {
      network.step(random.doubles(8, -1, 1).toArray(), out);
      System.arraycopy(out, 0, all, 4 * step, 4);
    }
    return all;
  }

  private static void sound(Modules modules) {
    assertEquals(List.of(), modules.now(LEGS).problems());
    for (int i = 0; i < modules.parts().size(); i++) {
      assertTrue(modules.uses().contains(i), "every design has a place");
    }
    assertEquals(modules, ModulesJson.modules(ModulesJson.toNode(modules)));
  }

  @Test
  void aSplitDesignMovesAsBefore() {
    for (int seed = 0; seed < 40; seed++) {
      Modules before = walker(seed);
      Modules after = changes(LEGS, Map.of(), new SplittableRandom(seed)).split(before, 77);
      sound(after);
      assertEquals(3, after.parts().size());
      assertEquals(77, after.parts().getLast().id());
      assertArrayEquals(movements(before.whole(LEGS)), movements(after.whole(LEGS)), 1e-9);
      // Legs next to each other stay together: never the front left one with the rear right one alone.
      assertTrue(
          !(after.uses().get(0).equals(after.uses().get(3)) && after.uses().get(1).equals(after.uses().get(2))));
      Modules again = changes(LEGS, Map.of(), new SplittableRandom(seed)).split(after, 78);
      sound(again);
      assertArrayEquals(movements(before.whole(LEGS)), movements(again.whole(LEGS)), 1e-9);
    }
  }

  @Test
  void aNewConnectionChangesNothingAtFirst() {
    for (int seed = 0; seed < 40; seed++) {
      Modules before = walker(seed);
      var changes = changes(LEGS, Map.of("weightProbability", "1"), new SplittableRandom(seed));
      Modules split = seed % 2 == 0 ? before : changes.split(before, 77);
      Modules after = changes.connect(changes.connect(split));
      sound(after);
      assertEquals(LEGS.connections().size() + 2, after.connections().size());
      assertArrayEquals(movements(before.whole(LEGS)), movements(after.whole(LEGS)), 1e-9);
      Modules later = changes.mutate(after);
      assertTrue(later.connections().getLast().weights().stream().anyMatch(w -> w != 0));
      Modules back = changes.disconnect(changes.disconnect(changes.disconnect(after)));
      sound(back);
      assertEquals(LEGS.connections().size(), back.connections().size());
    }
  }

  @Test
  void twoDesignsBecomeOne() {
    var changes = changes(LEGS, Map.of(), new SplittableRandom(2));
    Modules one = walker(3);
    assertEquals(one, changes.merge(one));
    int merged = 0;
    for (int seed = 0; seed < 40; seed++) {
      Modules two = changes.mutate(changes.split(one, 77));
      Modules after = changes.merge(two);
      sound(after);
      merged += after.parts().size() == 2 ? 1 : 0;
    }
    // Only if both need equally many signals.
    assertTrue(merged > 0, "merged " + merged);
  }

  @Test
  void parentsMixOrExchangeTheirDesigns() {
    var gentle = changes(LEGS, Map.of("newSynapse", "0", "lostSynapse", "0", "newNeuron", "0", "lostNeuron", "0"), new SplittableRandom(5));
    Modules parent = walker(1);
    Modules sister = gentle.mutate(parent);
    Modules between = gentle.mix(parent, sister);
    sound(between);
    for (int p = 0; p < 2; p++) {
      for (int s = 0; s < parent.parts().get(p).network().synapses().size(); s++) {
        double a = parent.parts().get(p).network().synapses().get(s).strength();
        double b = sister.parts().get(p).network().synapses().get(s).strength();
        double c = between.parts().get(p).network().synapses().get(s).strength();
        assertTrue(c >= Math.min(a, b) - 1e-12 && c <= Math.max(a, b) + 1e-12);
      }
    }
    Modules stranger = walker(2);
    assertEquals(parent, gentle.mix(parent, stranger));
    Modules child = gentle.exchange(parent, stranger);
    sound(child);
    int fromTheOther = 0;
    for (int p = 0; p < 2; p++) {
      Genome network = child.parts().get(p).network();
      boolean own = network.equals(parent.parts().get(p).network());
      assertTrue(own || network.equals(stranger.parts().get(p).network()));
      fromTheOther += own ? 0 : 1;
    }
    assertEquals(1, fromTheOther);
  }

  @Test
  void whatIsSwitchedOffDoesNotHappen() {
    ModulePlan plan = legs(new Freedom(false, false, false, false));
    var changes =
        changes(
            plan, Map.of("splitDesign", "1", "mergeDesigns", "1", "changeConnections", "1", "stepChange", "0"),
            new SplittableRandom(1));
    Modules modules = NetworkPlan.STANDARD.withModules(plan).first(FOUR_LEGS, EvolutionSettings.standard()).modules();
    for (int i = 1; i < 20; i++) {
      modules = changes.child(modules, null, i).modules();
    }
    assertEquals(2, modules.parts().size());
    assertEquals(plan.connections().size(), modules.connections().size());
    assertTrue(modules.parts().stream().allMatch(p -> p.step() == 1));
  }

  /** Everything at once, many times. */
  @Test
  void staysSoundOverManyGenerations() {
    var random = new SplittableRandom(9);
    var changes =
        changes(LEGS, Map.of("splitDesign", "0.4", "mergeDesigns", "0.2", "changeConnections", "0.5"), random);
    var all = new ArrayList<Modules>();
    all.add(NetworkPlan.STANDARD.withModules(LEGS).first(FOUR_LEGS, EvolutionSettings.standard()).modules());
    var sizes = new java.util.TreeSet<Integer>();
    for (int id = 1; id < 600; id++) {
      Modules parent = all.get(random.nextInt(Math.max(0, all.size() - 20), all.size()));
      Modules mate = random.nextInt(3) == 0 ? all.get(random.nextInt(all.size())) : null;
      Modules child = changes.child(parent, mate, id).modules();
      sound(child);
      child.whole(LEGS);
      sizes.add(child.parts().size());
      all.add(child);
    }
    assertTrue(sizes.size() >= 3, sizes.toString());
  }

  // ---- The first NMODE

  private static String node(String type, String label, double bias) {
    String transfer = type.equals("sensor") ? "id" : "tanh";
    return "<node type=\"%s\" label=\"%s\"><position x=\"1\" y=\"2\" z=\"0\"/><transferfunction name=\"%s\"/><bias value=\"%s\"/></node>"
        .formatted(type, label, transfer, bias);
  }

  private static String edge(String from, String to, double weight) {
    return "<edge source=\"%s\" destination=\"%s\" weight=\"%s\"/>".formatted(from, to, weight);
  }

  private static final String LEG =
      node("sensor", "angle", 0) + node("sensor", "foot", 0) + node("actuator", "hip", 0.3)
          + node("actuator", "knee", -0.2) + node("input", "input 1", 0.1) + node("output", "output 1", -0.4)
          + node("hidden", "hidden 0", 0.7) + edge("angle", "hip", 1.5) + edge("foot", "hidden 0", -0.8)
          + edge("hidden 0", "knee", 2.1) + edge("input 1", "hip", -1.1) + edge("knee", "knee", 0.6)
          + edge("hip", "output 1", 1.7);

  private static final String CPG =
      node("sensor", "light", 0) + node("connector", "left/input 1", 0) + node("connector", "left/output 1", 0)
          + node("connector", "right/input 1", 0) + node("connector", "right/output 1", 0)
          + edge("left/output 1", "right/input 1", -2.5) + edge("right/output 1", "left/input 1", 1.9)
          + edge("light", "left/input 1", 0.9) + edge("left/input 1", "left/output 1", 0.4);

  private static final String FILE =
      "<?xml version=\"1.0\"?><nmode version=\"0.1.5\"><configuration/><population generation=\"3\">"
          + "<individual id=\"1\" fitness=\"0.5\"><module name=\"left\">" + LEG.replace("1.5", "9") + "</module></individual>"
          + "<individual id=\"2\" fitness=\"7\"><module name=\"left\">" + LEG + "</module><module name=\"right\">"
          + "<copy name=\"left\"/><mirror x=\"true\" y=\"false\" z=\"false\"/></module><module name=\"cpg\">" + CPG
          + "</module></individual></population></nmode>";

  /** The formulas of the old program: all neurons at the same time, also the sensors, so they are one step late. */
  private static double[] old(double[][] sensors) {
    List<NmodeXml.Module> modules;
    try {
      Path file = Files.createTempFile("old", ".xml");
      Files.writeString(file, FILE);
      modules = NmodeImport.best(NmodeXml.read(file));
      Files.delete(file);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    var values = new HashMap<String, Double>();
    var all = new ArrayList<Double>();
    for (double[] now : sensors) {
      var next = new HashMap<String, Double>();
      int sensor = 0;
      var motors = new ArrayList<String>();
      for (NmodeXml.Module m : modules) {
        NmodeXml.Module real = m.copyOf() == null ? m : modules.getFirst();
        for (NmodeXml.Node n : real.nodes()) {
          String name = m.name() + "/" + n.label();
          if (n.type().equals("sensor")) {
            next.put(name, now[sensor++]);
          } else if (!n.type().equals("connector")) {
            double sum = n.bias();
            for (NmodeXml.Module place : modules) {
              NmodeXml.Module inside = place.copyOf() == null ? place : modules.getFirst();
              for (NmodeXml.Edge e : inside.edges()) {
                String target = e.destination().contains("/") ? e.destination() : place.name() + "/" + e.destination();
                String source = e.source().contains("/") ? e.source() : place.name() + "/" + e.source();
                if (target.equals(name)) {
                  sum += e.weight() * values.getOrDefault(source, 0.0);
                }
              }
            }
            next.put(name, Math.tanh(sum));
            if (n.type().equals("actuator")) {
              motors.add(name);
            }
          }
        }
      }
      values.clear();
      values.putAll(next);
      motors.forEach(m -> all.add(next.get(m)));
    }
    return all.stream().mapToDouble(d -> d).toArray();
  }

  private static final Spec TWO_LEGS =
      new Spec(
          List.of(
              new Channel("left angle", -1, 1), new Channel("left foot", 0, 1), new Channel("right angle", -1, 1),
              new Channel("right foot", 0, 1), new Channel("light", -1, 1)),
          channels("left hip", "left knee", "right hip", "right knee"));

  private static NmodeImport.Result imported(Spec robot, Path folder) throws IOException {
    Path file = Files.writeString(folder.resolve("generation-3.xml"), FILE);
    return ModuleFiles.read(file, robot);
  }

  @Test
  void anOldFileGivesTheSameMovements(@TempDir Path folder) throws IOException {
    NmodeImport.Result result = imported(TWO_LEGS, folder);
    assertEquals(List.of(), result.notes());
    assertEquals(List.of(), result.plan().problems());
    assertEquals(List.of("left", "cpg"), result.plan().designs().stream().map(Design::name).toList());
    assertTrue(result.plan().places().get(1).mirrored());

    var random = new SplittableRandom(4);
    double[][] sensors = new double[40][];
    Arrays.setAll(sensors, i -> random.doubles(5, -1, 1).toArray());
    double[] old = old(sensors);
    var network =
        new Network(
            NetworkPlan.STANDARD.withModules(result.plan()).first(TWO_LEGS, EvolutionSettings.standard()).genome());
    double[] out = new double[4];
    for (int step = 0; step < sensors.length; step++) {
      // The old program used the values of the step before.
      double[] in = step == 0 ? new double[5] : sensors[step - 1].clone();
      for (int i = 0; i < in.length; i++) {
        in[i] = TWO_LEGS.sensors().get(i).toUnit(in[i]);
      }
      network.step(in, out);
      for (int m = 0; m < 4; m++) {
        assertEquals(old[4 * step + m], out[m], 1e-12, "motor " + m + " in step " + step);
      }
    }
  }

  @Test
  void leavesOutSensorsThatTheRobotDoesNotHave(@TempDir Path folder) throws IOException {
    var blind = new Spec(TWO_LEGS.sensors().subList(0, 4), TWO_LEGS.motors());
    NmodeImport.Result result = imported(blind, folder);
    assertEquals(List.of("The robot has no sensor for \"cpg/light\". It is left out"), result.notes());
    assertEquals(List.of(), result.plan().problems());
    assertEquals(3, result.plan().designs().get(1).start().synapses().size());
    var bare = new Spec(TWO_LEGS.sensors(), TWO_LEGS.motors().subList(0, 3));
    assertTrue(assertThrows(IOException.class, () -> imported(bare, folder)).getMessage().contains("have 4 motors"));
  }

  @Test
  void goesOnFromAnOldFile(@TempDir Path folder) throws IOException {
    ModulePlan plan = imported(TWO_LEGS, folder).plan();
    Modules modules =
        new NetworkPlan(Transfer.TANH, nmode.cholsey.SynapseMode.CONVENTIONAL, null, null)
            .withModules(plan).first(TWO_LEGS, EvolutionSettings.standard()).modules();
    Modules child = changes(plan, Map.of(), new SplittableRandom(1)).mutate(modules);
    assertNotEquals(modules, child);
    assertEquals(
        IntStream.range(0, 2).boxed().toList(), child.parts().stream().map(p -> (int) p.id()).toList());
  }
}
