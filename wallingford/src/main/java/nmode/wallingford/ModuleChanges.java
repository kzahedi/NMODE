package nmode.wallingford;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.ToDoubleFunction;
import java.util.random.RandomGenerator;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.donnington.Values;
import nmode.wallingford.ModulePlan.Connection;
import nmode.wallingford.ModulePlan.Place;
import nmode.wallingford.ModulePlan.Shape;
import nmode.wallingford.Modules.Part;

/**
 * Makes a child with modules from one or two parents. Splitting a design and a new connection change nothing in the
 * movements at first, so evolution can use them later without a loss now.
 */
final class ModuleChanges {
  private static final double SMALLEST_STEP = 0.01;
  private static final double LARGEST_STEP = 10;
  /** From this share of common synapses on, two networks count as close relatives. */
  private static final double CLOSE = 0.8;

  private final ModulePlan plan;
  private final Mutation mutation;
  private final RandomGenerator random;
  private final double stepChange;
  private final double split;
  private final double merge;
  private final double connect;

  ModuleChanges(ModulePlan plan, Mutation mutation, Values settings, RandomGenerator random) {
    this.plan = plan;
    this.mutation = mutation;
    this.random = random;
    stepChange = settings.number("stepChange");
    split = plan.freedom().split() ? settings.number("splitDesign") : 0;
    merge = plan.freedom().merge() ? settings.number("mergeDesigns") : 0;
    connect = plan.freedom().connections() ? settings.number("changeConnections") : 0;
  }

  /** @param exchanged whether it has a whole design from the second parent */
  record Child(Modules modules, boolean exchanged) {}

  /**
   * @param mate the second parent or null
   * @param id of the child, also for a design that begins with it
   */
  Child child(Modules parent, Modules mate, long id) {
    Modules child = parent;
    if (mate != null) {
      child = mix(parent, mate);
      if (child == parent) {
        child = exchange(parent, mate);
        if (child != parent) {
          return new Child(child, true); // Another network is change enough.
        }
      }
    }
    if (happens(split)) {
      child = split(child, plan.designs().size() + id);
    }
    if (happens(merge)) {
      child = merge(child);
    }
    if (happens(connect)) {
      child = random.nextBoolean() ? connect(child) : disconnect(child);
    }
    return new Child(mutate(child), false);
  }

  private boolean happens(double probability) {
    return probability > 0 && random.nextDouble() < probability;
  }

  private <T> T any(List<T> list) {
    return list.get(random.nextInt(list.size()));
  }

  private boolean evolves(Part part) {
    return plan.designs().get(part.design()).evolve();
  }

  // ---- One parent

  /** Changes every design once, however many places it has. */
  Modules mutate(Modules parent) {
    ModulePlan now = parent.now(plan);
    var parts = new ArrayList<Part>();
    for (int i = 0; i < parent.parts().size(); i++) {
      Part part = parent.parts().get(i);
      if (!evolves(part)) {
        parts.add(part);
        continue;
      }
      double step = part.step();
      if (stepChange > 0) {
        step = Math.clamp(step * Math.exp(stepChange * random.nextGaussian()), SMALLEST_STEP, LARGEST_STEP);
      }
      Shape shape = now.shape(i);
      Genome network = mutation.mutate(part.network(), random, shape::sends, shape::receives, step);
      parts.add(new Part(part.id(), part.design(), step, shape.coupling() ? withoutForeign(network, shape) : network));
    }
    var connections = new ArrayList<Connection>();
    for (Connection c : parent.connections()) {
      if (now.coupling(c.one()) || now.coupling(c.other())) {
        connections.add(c);
        continue;
      }
      var weights = new ArrayList<Double>();
      for (int k = 0; k < c.there() + c.back(); k++) {
        int to = k < c.there() ? c.other() : c.one();
        weights.add(mutation.changeWeight(c.weight(k), random, parts.get(parent.uses().get(to)).step()));
      }
      connections.add(c.withWeights(weights));
    }
    return new Modules(parts, parent.uses(), connections);
  }

  /** What belongs to the neighbours of a coupling has its values there, and here only a place. */
  private static Genome withoutForeign(Genome network, Shape shape) {
    var neurons = new ArrayList<>(network.neurons());
    for (int i = shape.sensors(); i < shape.fixed(); i++) {
      neurons.set(i, NeuronGene.of(NeuronType.OUTPUT));
    }
    return network.with(neurons, network.synapses());
  }

  /** One design becomes two with the same network. Places next to each other stay together. */
  Modules split(Modules parent, long id) {
    record Cut(int part, Set<Integer> away) {}
    var cuts = new ArrayList<Cut>();
    for (int i = 0; i < parent.parts().size(); i++) {
      if (!evolves(parent.parts().get(i))) {
        continue;
      }
      var places = new ArrayList<Integer>();
      for (int p = 0; p < parent.uses().size(); p++) {
        if (parent.uses().get(p) == i) {
          places.add(p);
        }
      }
      var found = new HashSet<Set<Integer>>();
      for (ToDoubleFunction<Place> axis : List.<ToDoubleFunction<Place>>of(Place::x, Place::y)) {
        var values = new TreeSet<Double>();
        places.forEach(p -> values.add(axis.applyAsDouble(plan.places().get(p))));
        for (double limit : values) {
          var away = new HashSet<Integer>();
          places.stream().filter(p -> axis.applyAsDouble(plan.places().get(p)) > limit).forEach(away::add);
          if (!away.isEmpty() && found.add(away)) {
            cuts.add(new Cut(i, away));
          }
        }
      }
    }
    if (cuts.isEmpty()) {
      return parent;
    }
    Cut cut = any(cuts);
    Part old = parent.parts().get(cut.part());
    var parts = new ArrayList<>(parent.parts());
    parts.add(new Part(id, old.design(), old.step(), old.network()));
    var uses = new ArrayList<>(parent.uses());
    cut.away().forEach(p -> uses.set(p, parts.size() - 1));
    return fitted(parts, uses, parent, cut.part());
  }

  /** Two designs that move the same kind of joints become one. The places of the other one change their movements. */
  Modules merge(Modules parent) {
    ModulePlan now = parent.now(plan);
    var pairs = new ArrayList<int[]>();
    for (int i = 0; i < parent.parts().size(); i++) {
      for (int k = 0; k < parent.parts().size(); k++) {
        if (i != k && evolves(parent.parts().get(i)) && evolves(parent.parts().get(k)) && alike(now, i, k)) {
          pairs.add(new int[] {i, k});
        }
      }
    }
    if (pairs.isEmpty()) {
      return parent;
    }
    int[] pair = any(pairs);
    int stays = pair[0];
    int goes = pair[1];
    var parts = new ArrayList<>(parent.parts());
    parts.remove(goes);
    List<Integer> uses =
        parent.uses().stream().map(u -> u == goes ? stays : u).map(u -> u > goes ? u - 1 : u).toList();
    return new Modules(parts, uses, parent.connections());
  }

  private static boolean alike(ModulePlan now, int one, int other) {
    return now.shape(one).equals(now.shape(other)) && meaning(now, one).equals(meaning(now, other));
  }

  private static List<List<String>> meaning(ModulePlan now, int design) {
    Place place = now.places().stream().filter(p -> p.design() == design).findFirst().orElseThrow();
    return List.of(
        place.sensors().stream().map(s -> PlanEditor.withoutPosition(now.sensors().get(s))).toList(),
        place.motors().stream().map(m -> PlanEditor.withoutPosition(now.motors().get(m))).toList());
  }

  /** Two modules that had nothing to do with each other get a signal in each direction. Near ones more often. */
  Modules connect(Modules parent) {
    ModulePlan now = parent.now(plan);
    int places = now.places().size();
    if (parent.connections().size() >= plan.connections().size() + places) {
      return parent;
    }
    var pairs = new ArrayList<int[]>();
    var weights = new ArrayList<Double>();
    double sum = 0;
    for (int a = 0; a < places; a++) {
      for (int b = a + 1; b < places; b++) {
        int one = a;
        int other = b;
        if (now.coupling(a) || now.coupling(b)
            || !evolves(parent.parts().get(parent.uses().get(a))) || !evolves(parent.parts().get(parent.uses().get(b)))
            || parent.connections().stream()
                .anyMatch(c -> Set.of(c.one(), c.other()).equals(Set.of(one, other)))) {
          continue;
        }
        Place p = now.places().get(a);
        Place q = now.places().get(b);
        pairs.add(new int[] {a, b});
        weights.add(1 / (0.1 + Math.hypot(p.x() - q.x(), p.y() - q.y())));
        sum += weights.getLast();
      }
    }
    if (pairs.isEmpty()) {
      return parent;
    }
    double chosen = random.nextDouble() * sum;
    int k = 0;
    while (k < pairs.size() - 1 && chosen >= weights.get(k)) {
      chosen -= weights.get(k++);
    }
    int[] pair = pairs.get(k);
    PlanEditor editor = PlanEditor.of(now);
    editor.connect(editor.places().get(pair[0]), editor.places().get(pair[1]));
    Modules child = after(editor, parent);
    for (int place : pair) {
      // A neuron that another place uses already does something. Only a new one can be wired without an effect.
      Shape before = now.shape(parent.uses().get(place));
      child =
          wired(child, place, before.in() == now.signals(place, true), before.out() == now.signals(place, false));
    }
    return child;
  }

  /** The new signal gets something to say and somebody who listens. The weight between them is still 0. */
  private Modules wired(Modules modules, int place, boolean newIn, boolean newOut) {
    ModulePlan now = modules.now(plan);
    int use = modules.uses().get(place);
    Part part = modules.parts().get(use);
    Shape shape = now.shape(use);
    int in = shape.firstIn() + now.signals(place, true) - 1;
    int out = shape.firstOut() + now.signals(place, false) - 1;
    var synapses = new ArrayList<>(part.network().synapses());
    var inside = new ArrayList<Integer>();
    for (int i = 0; i < part.network().neurons().size(); i++) {
      if (i < shape.firstIn() || i >= shape.fixed()) {
        inside.add(i);
      }
    }
    double size = part.step() * mutation.weightStep();
    if (newOut && synapses.stream().noneMatch(s -> s.target() == out)) {
      synapses.add(SynapseGene.of(any(inside), out, size * random.nextGaussian()));
    }
    List<Integer> moving = inside.stream().filter(shape::receives).toList();
    if (newIn && synapses.stream().noneMatch(s -> s.source() == in) && !moving.isEmpty()) {
      synapses.add(SynapseGene.of(in, any(moving), size * random.nextGaussian()));
    }
    var parts = new ArrayList<>(modules.parts());
    parts.set(
        use, new Part(part.id(), part.design(), part.step(), part.network().with(part.network().neurons(), synapses)));
    return new Modules(parts, modules.uses(), modules.connections());
  }

  /** Takes away the weakest of the connections that evolution made. Those of the plan stay. */
  Modules disconnect(Modules parent) {
    int weakest = -1;
    double least = Double.POSITIVE_INFINITY;
    for (int i = plan.connections().size(); i < parent.connections().size(); i++) {
      double strength = parent.connections().get(i).weights().stream().mapToDouble(Math::abs).max().orElse(0);
      if (strength < least) {
        weakest = i;
        least = strength;
      }
    }
    if (weakest < 0) {
      return parent;
    }
    PlanEditor editor = PlanEditor.of(parent.now(plan));
    editor.disconnect(editor.links().get(weakest));
    return after(editor, parent);
  }

  /** The networks as the editor has made them fit. It may have another order. */
  private Modules after(PlanEditor editor, Modules before) {
    List<String> names = before.now(plan).designs().stream().map(ModulePlan.Design::name).toList();
    ModulePlan now = editor.plan();
    var parts = new ArrayList<Part>();
    for (ModulePlan.Design d : now.designs()) {
      Part old = before.parts().get(names.indexOf(d.name()));
      parts.add(new Part(old.id(), old.design(), old.step(), d.start()));
    }
    return new Modules(parts, now.places().stream().map(Place::design).toList(), now.connections());
  }

  /**
   * After a split, one of the two can have neurons for signals that only the other one needs. Those for
   * signals from outside have a bias and so an effect even without a signal; they go on as hidden neurons.
   *
   * @param origin where the last part comes from
   */
  private Modules fitted(List<Part> parts, List<Integer> uses, Modules before, int origin) {
    ModulePlan then = before.now(plan);
    var fitted = new ArrayList<Part>();
    ModulePlan now = new Modules(parts, uses, before.connections()).now(plan);
    for (int i = 0; i < parts.size(); i++) {
      Part part = parts.get(i);
      int old = i < before.parts().size() ? i : origin;
      fitted.add(
          new Part(
              part.id(), part.design(), part.step(), withFewerSignals(part.network(), then.shape(old), now.shape(i))));
    }
    return new Modules(fitted, uses, before.connections());
  }

  private static Genome withFewerSignals(Genome network, Shape then, Shape now) {
    if (then.equals(now)) {
      return network;
    }
    int[] where = new int[network.neurons().size()];
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < where.length; i++) {
      boolean lost =
          i >= then.firstIn() + now.in() && i < then.firstOut() || i >= then.firstOut() + now.out() && i < then.fixed();
      where[i] = lost ? -1 : neurons.size();
      if (!lost) {
        neurons.add(network.neurons().get(i));
      }
    }
    for (int i = then.firstIn() + now.in(); i < then.firstOut() && !then.coupling(); i++) {
      int index = i;
      if (network.synapses().stream().anyMatch(s -> s.source() == index)) {
        where[i] = neurons.size();
        neurons.add(Modules.hidden(network.neurons().get(i)));
      }
    }
    var synapses = new ArrayList<SynapseGene>();
    for (SynapseGene s : network.synapses()) {
      if (where[s.source()] >= 0 && where[s.target()] >= 0) {
        synapses.add(new SynapseGene(where[s.source()], where[s.target()], s.strength(), s.type(), s.process()));
      }
    }
    return network.with(neurons, synapses);
  }

  // ---- Two parents

  private record Pair(int mine, Part partner, boolean sameLine) {}

  /** For each design that may be exchanged, one of the mate with the same origin and equally many neurons for signals. */
  private List<Pair> pairs(Modules parent, Modules mate) {
    ModulePlan mine = parent.now(plan);
    ModulePlan theirs = mate.now(plan);
    var pairs = new ArrayList<Pair>();
    for (int i = 0; i < parent.parts().size(); i++) {
      Part part = parent.parts().get(i);
      ModulePlan.Design origin = plan.designs().get(part.design());
      if (!origin.evolve() || !origin.swap()) {
        continue;
      }
      var possible = new ArrayList<Pair>();
      for (int k = 0; k < mate.parts().size(); k++) {
        Part other = mate.parts().get(k);
        if (other.design() == part.design() && theirs.shape(k).equals(mine.shape(i))) {
          var pair = new Pair(i, other, other.id() == part.id());
          if (pair.sameLine()) {
            possible.clear();
            possible.add(pair);
            break;
          }
          possible.add(pair);
        }
      }
      if (!possible.isEmpty()) {
        pairs.add(any(possible));
      }
    }
    return pairs;
  }

  /** Close relatives: the values of all designs come to lie between those of the parents. Otherwise the same parent. */
  Modules mix(Modules parent, Modules mate) {
    List<Pair> pairs = pairs(parent, mate);
    if (pairs.isEmpty()
        || !pairs.stream().allMatch(p -> p.sameLine() && close(parent.parts().get(p.mine()), p.partner()))) {
      return parent;
    }
    var parts = new ArrayList<>(parent.parts());
    for (Pair p : pairs) {
      parts.set(p.mine(), between(parts.get(p.mine()), p.partner(), random.nextDouble()));
    }
    return new Modules(parts, parent.uses(), parent.connections());
  }

  private static Map<List<Integer>, SynapseGene> synapses(Genome network) {
    var all = new HashMap<List<Integer>, SynapseGene>();
    network.synapses().forEach(s -> all.put(List.of(s.source(), s.target()), s));
    return all;
  }

  private static boolean close(Part one, Part other) {
    if (one.network().neurons().size() != other.network().neurons().size()) {
      return false;
    }
    Set<List<Integer>> mine = synapses(one.network()).keySet();
    Set<List<Integer>> theirs = synapses(other.network()).keySet();
    long common = mine.stream().filter(theirs::contains).count();
    return 2 * common >= CLOSE * (mine.size() + theirs.size());
  }

  private static Part between(Part one, Part other, double share) {
    Map<List<Integer>, SynapseGene> theirs = synapses(other.network());
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < one.network().neurons().size(); i++) {
      NeuronGene n = one.network().neurons().get(i);
      neurons.add(n.withBias(between(n.bias(), other.network().neurons().get(i).bias(), share)));
    }
    var synapses = new ArrayList<SynapseGene>();
    for (SynapseGene s : one.network().synapses()) {
      SynapseGene t = theirs.get(List.of(s.source(), s.target()));
      synapses.add(t == null ? s : s.withStrength(between(s.strength(), t.strength(), share)));
    }
    return new Part(
        one.id(), one.design(), one.step() * Math.pow(other.step() / one.step(), share),
        one.network().with(neurons, synapses));
  }

  private static double between(double one, double other, double share) {
    return one + share * (other - one);
  }

  /** Distant relatives: one whole design comes from the other parent. */
  Modules exchange(Modules parent, Modules mate) {
    List<Pair> different =
        pairs(parent, mate).stream()
            .filter(p -> !p.partner().network().equals(parent.parts().get(p.mine()).network()))
            .toList();
    if (different.isEmpty()) {
      return parent;
    }
    Pair pair = any(different);
    Part old = parent.parts().get(pair.mine());
    var parts = new ArrayList<>(parent.parts());
    parts.set(pair.mine(), new Part(old.id(), old.design(), pair.partner().step(), pair.partner().network()));
    return new Modules(parts, parent.uses(), parent.connections());
  }
}
