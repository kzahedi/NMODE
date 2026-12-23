package nmode.wallingford;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import nmode.donnington.Channel;
import nmode.donnington.Spec;
import nmode.reading.NmodeXml;
import nmode.reading.NmodeXml.Module;
import nmode.reading.NmodeXml.Node;
import nmode.wallingford.ModulePlan.Connection;
import nmode.wallingford.ModulePlan.Design;
import nmode.wallingford.ModulePlan.Freedom;
import nmode.wallingford.ModulePlan.Place;

/**
 * Turns the modules of the first NMODE into a plan with networks.
 *
 * <p>The files have no names for the sensors and motors of the robot. The first sensor of the first module is the first
 * one of the robot, and so on, over all modules.
 *
 * <p>There, sensors were neurons of their own, which passed their value on one step later. Here they pass it on at
 * once. And there, the network got the values of the sensors as they are, for example 0 and 1 from a foot. Here every
 * range becomes -1 to 1, so the weights and biases are converted.
 */
public final class NmodeImport {
  /** @param notes what could not be taken over as it was, for the person who imports */
  public record Result(ModulePlan plan, List<String> notes) {}

  private final List<Module> modules;
  private final Spec robot;
  private final Map<String, Module> byName = new LinkedHashMap<>();
  private final List<String> notes = new ArrayList<>();

  private NmodeImport(List<Module> modules, Spec robot) {
    this.modules = modules;
    this.robot = robot;
    for (Module m : modules) {
      if (byName.put(m.name(), m) != null) {
        throw new IllegalArgumentException("Two modules have the name \"%s\"".formatted(m.name()));
      }
    }
  }

  /** The best individual of the file, or the configuration if there is none. */
  public static List<Module> best(NmodeXml.Contents file) {
    return file.population().stream()
        .filter(i -> Double.isFinite(i.fitness()))
        .max(Comparator.comparingDouble(NmodeXml.Individual::fitness))
        .or(() -> file.population().stream().findFirst())
        .map(NmodeXml.Individual::modules)
        .orElse(file.configuration());
  }

  public static Result read(List<Module> modules, Spec robot) {
    return new NmodeImport(modules, robot).result();
  }

  private Module original(Module m) {
    if (m.copyOf() == null) {
      return m;
    }
    Module original = byName.get(m.copyOf());
    if (original == null || original.copyOf() != null) {
      throw new IllegalArgumentException(
          "\"%s\" is a copy of \"%s\", which is no module with a network".formatted(m.name(), m.copyOf()));
    }
    return original;
  }

  private static List<Node> nodes(Module m, String type) {
    return m.nodes().stream().filter(n -> n.type().equals(type)).toList();
  }

  private Result result() {
    var designs = new ArrayList<Design>();
    var designOf = new HashMap<String, Integer>();
    var placeOf = new HashMap<String, Integer>();
    // The sensors that this robot really has. Those at the end of a design can be missing.
    var kept = new HashMap<String, Integer>();
    int sensor = 0;
    int motor = 0;
    var places = new ArrayList<Place>();
    for (Module m : modules) {
      Module original = original(m);
      if (m == original) {
        designOf.put(m.name(), designOf.size());
      }
      placeOf.put(m.name(), places.size());
      var sensors = new ArrayList<Integer>();
      for (Node n : nodes(original, "sensor")) {
        if (sensor < robot.sensors().size()) {
          sensors.add(sensor);
        } else {
          notes.add("The robot has no sensor for \"%s/%s\". It is left out".formatted(m.name(), n.label()));
        }
        sensor++;
      }
      kept.merge(original.name(), sensors.size(), Math::min);
      var motors = new ArrayList<Integer>();
      for (int i = 0; i < nodes(original, "actuator").size(); i++) {
        motors.add(motor++);
      }
      double[] at = middle(m, original);
      places.add(new Place(m.name(), -1, sensors, motors, m.mirrored(), at[0], at[1]));
    }
    if (motor != robot.motors().size()) {
      throw new IllegalArgumentException(
          "The modules have %d motors, but the robot has %d".formatted(motor, robot.motors().size()));
    }
    if (sensor < robot.sensors().size()) {
      notes.add(
          "The modules do not use the last %d sensors of the robot: %s"
              .formatted(
                  robot.sensors().size() - sensor,
                  ModulePlan.names(robot.sensors().subList(sensor, robot.sensors().size()))));
    }
    for (int p = 0; p < places.size(); p++) {
      Place place = places.get(p);
      String original = original(modules.get(p)).name();
      places.set(
          p,
          new Place(
              place.name(), designOf.get(original), place.sensors().subList(0, kept.get(original)), place.motors(),
              place.mirrored(), place.x(), place.y()));
    }

    var connections = new ArrayList<Connection>();
    for (Module m : modules) {
      if (m.copyOf() != null) {
        continue;
      }
      var neighbours = new LinkedHashMap<String, Integer>();
      for (Node n : nodes(m, "connector")) {
        neighbours.putIfAbsent(moduleOf(n), 0);
      }
      if (!neighbours.isEmpty() && modules.stream().anyMatch(other -> m.name().equals(other.copyOf()))) {
        // The labels of the connectors name fixed modules, so a copy would connect the same ones again.
        throw new IllegalArgumentException("\"%s\" has connectors and is copied. That cannot be read".formatted(m.name()));
      }
      for (String neighbour : neighbours.keySet()) {
        Integer other = placeOf.get(neighbour);
        if (other == null) {
          throw new IllegalArgumentException("\"%s\" connects \"%s\", which does not exist".formatted(m.name(), neighbour));
        }
        Module there = original(modules.get(other));
        connections.add(
            new Connection(placeOf.get(m.name()), other, nodes(there, "input").size(), nodes(there, "output").size()));
      }
    }
    for (Module m : modules) {
      if (m.copyOf() == null) {
        boolean coupling = !nodes(m, "connector").isEmpty();
        designs.add(new Design(m.name(), coupling, true, true, network(m, ranges(m, places), coupling)));
      }
    }
    return new Result(
        new ModulePlan(
            ModulePlan.names(robot.sensors()), ModulePlan.names(robot.motors()), designs, places, connections,
            Freedom.STANDARD),
        notes);
  }

  /** The sensors of a design as the robot has them. They must be alike at all places, because the network is the same. */
  private List<Channel> ranges(Module m, List<Place> places) {
    List<Channel> first = null;
    for (int p = 0; p < places.size(); p++) {
      if (original(modules.get(p)) != m) {
        continue;
      }
      List<Channel> here = places.get(p).sensors().stream().map(robot.sensors()::get).toList();
      if (first == null) {
        first = here;
      }
      for (int i = 0; i < here.size(); i++) {
        if (here.get(i).min() != first.get(i).min() || here.get(i).max() != first.get(i).max()) {
          throw new IllegalArgumentException(
              "\"%s\" and \"%s\" share a network, but have different ranges"
                  .formatted(first.get(i).name(), here.get(i).name()));
        }
      }
    }
    return first;
  }

  private static String moduleOf(Node connector) {
    int slash = connector.label().indexOf('/');
    if (slash < 1) {
      throw new IllegalArgumentException("The connector \"%s\" names no module".formatted(connector.label()));
    }
    return connector.label().substring(0, slash);
  }

  /** The neurons in the order of {@link ModulePlan.Shape}: sensors, motors, signals in, signals out, hidden. */
  private Genome network(Module m, List<Channel> ranges, boolean coupling) {
    int sensors = ranges.size();
    if (coupling && !(nodes(m, "actuator").isEmpty() && nodes(m, "input").isEmpty() && nodes(m, "output").isEmpty())) {
      throw new IllegalArgumentException(
          "\"%s\" has connectors and also motors, inputs or outputs. That cannot be read".formatted(m.name()));
    }
    var index = new HashMap<String, Integer>();
    var neurons = new ArrayList<NeuronGene>();
    for (Node n : nodes(m, "sensor").subList(0, sensors)) {
      add(index, neurons, n.label(), NeuronGene.of(NeuronType.INPUT));
    }
    for (Node n : nodes(m, "actuator")) {
      add(index, neurons, n.label(), neuron(m, n, NeuronType.OUTPUT));
    }
    if (coupling) {
      var neighbours = nodes(m, "connector").stream().map(NmodeImport::moduleOf).distinct().toList();
      for (String type : List.of("input", "output")) {
        for (String neighbour : neighbours) {
          for (Node n : nodes(original(byName.get(neighbour)), type)) {
            add(index, neurons, neighbour + "/" + n.label(), NeuronGene.of(NeuronType.OUTPUT));
          }
        }
      }
    } else {
      for (String type : List.of("input", "output")) {
        for (Node n : nodes(m, type)) {
          add(index, neurons, n.label(), neuron(m, n, NeuronType.OUTPUT));
        }
      }
    }
    for (Node n : nodes(m, "hidden")) {
      add(index, neurons, n.label(), neuron(m, n, NeuronType.HIDDEN));
    }
    // A sensor that the robot does not have always gave the same value.
    var constant = new HashMap<String, Double>();
    nodes(m, "sensor").stream().skip(sensors).forEach(n -> constant.put(n.label(), n.bias()));
    var synapses = new ArrayList<SynapseGene>();
    for (NmodeXml.Edge e : m.edges()) {
      Integer source = index.get(e.source());
      Integer target = index.get(e.destination());
      if (source == null && !constant.containsKey(e.source()) || target == null) {
        throw new IllegalArgumentException(
            "\"%s\" has a synapse from \"%s\" to \"%s\", but not both neurons"
                .formatted(m.name(), e.source(), e.destination()));
      }
      double weight = e.weight();
      double always = 0;
      if (source == null) {
        always = weight * constant.get(e.source());
      } else if (source < sensors) {
        Channel range = ranges.get(source);
        always = weight * range.fromUnit(0);
        weight *= range.fromUnit(1) - range.fromUnit(0);
      }
      if (always != 0) {
        if (coupling) {
          notes.add(
              "\"%s\" gave \"%s\" a constant %.3f, which a coupling cannot do here. It is left out"
                  .formatted(e.source(), e.destination(), always));
        } else {
          neurons.set(target, neurons.get(target).withBias(neurons.get(target).bias() + always));
        }
      }
      if (source != null) {
        synapses.add(SynapseGene.of(source, target, weight));
      }
    }
    return Genome.of(Transfer.TANH, neurons, synapses);
  }

  private static void add(Map<String, Integer> index, List<NeuronGene> neurons, String label, NeuronGene gene) {
    if (index.put(label, neurons.size()) != null) {
      throw new IllegalArgumentException("Two neurons have the label \"%s\"".formatted(label));
    }
    neurons.add(gene);
  }

  private static NeuronGene neuron(Module m, Node n, NeuronType type) {
    if (!n.transfer().equals("tanh")) {
      throw new IllegalArgumentException(
          "\"%s/%s\" has the transfer function \"%s\", but only tanh can be read".formatted(m.name(), n.label(), n.transfer()));
    }
    return NeuronGene.of(type).withBias(n.bias());
  }

  /** The centre of the neurons, for the picture. */
  private static double[] middle(Module m, Module original) {
    double x = original.nodes().stream().mapToDouble(Node::x).average().orElse(0);
    double y = original.nodes().stream().mapToDouble(Node::y).average().orElse(0);
    return new double[] {m.mirrored() ? -x : x, y};
  }
}
