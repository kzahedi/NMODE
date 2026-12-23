package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.donnington.Channel;
import nmode.donnington.Spec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * How the controller of a robot is divided into modules. The idea is that of the first NMODE (arXiv 1701.05121): a design is a
 * small network that evolves once and can be built in at several places. Modules exchange signals only over the
 * connections.
 *
 * <p>There are two kinds of designs. A module has sensors and motors, and for its connections neurons that take in or
 * give out one signal each. A coupling has no such neurons; it connects those of the modules around it, possibly with
 * sensors and hidden neurons of its own.
 *
 * @param sensors names of all sensors of the robot, in order. Those in no place are not used
 * @param motors names of all motors of the robot, in order. Each must be in one place
 */
public record ModulePlan(
    List<String> sensors,
    List<String> motors,
    List<Design> designs,
    List<Place> places,
    List<Connection> connections,
    Freedom freedom) {

  /**
   * @param coupling whether it connects modules instead of moving something
   * @param evolve whether evolution may change it
   * @param swap whether parents may exchange it
   * @param start the first network, or null for one without synapses
   */
  public record Design(String name, boolean coupling, boolean evolve, boolean swap, Genome start) {}

  /**
   * Where a design is built in.
   *
   * @param design its number in the list of designs
   * @param sensors numbers of the sensors of the robot; the order says which one belongs to which input of the design
   * @param motors the same for the motors
   * @param mirrored for the picture only: the network is the same on both sides
   * @param x position in the picture, like y
   */
  public record Place(
      String name, int design, List<Integer> sensors, List<Integer> motors, boolean mirrored, double x, double y) {
    public Place {
      sensors = List.copyOf(sensors);
      motors = List.copyOf(motors);
    }
  }

  /**
   * @param one number of a place
   * @param other number of another place
   * @param there how many signals go from one to the other
   * @param back how many go the other way
   * @param weights one for each signal, first those there; empty if they are all 0. Only between two modules, because a
   *     coupling has its own synapses
   */
  public record Connection(int one, int other, int there, int back, List<Double> weights) {
    public Connection {
      weights = List.copyOf(weights);
    }

    public Connection(int one, int other, int there, int back) {
      this(one, other, there, back, List.of());
    }

    double weight(int signal) {
      return weights.isEmpty() ? 0 : weights.get(signal);
    }

    Connection withWeights(List<Double> values) {
      return new Connection(one, other, there, back, values);
    }
  }

  /** What evolution may do with the plan itself. */
  public record Freedom(boolean split, boolean merge, boolean connections, boolean modules) {
    public static final Freedom STANDARD = new Freedom(true, true, true, false);
  }

  public ModulePlan {
    sensors = List.copyOf(sensors);
    motors = List.copyOf(motors);
    designs = List.copyOf(designs);
    places = List.copyOf(places);
    connections = List.copyOf(connections);
  }

  /** Everything that would keep a run from working, in words for the person who made the plan. Empty if it is fine. */
  public List<String> problems() {
    var found = new ArrayList<String>();
    if (places.isEmpty()) {
      return List.of("There is no module yet");
    }
    var placeNames = new HashSet<String>();
    for (Place p : places) {
      if (p.name().isBlank() || !placeNames.add(p.name())) {
        found.add("Every place needs a name of its own. \"%s\" is empty or used twice".formatted(p.name()));
      }
    }
    var designNames = new HashSet<String>();
    for (Design d : designs) {
      if (d.name().isBlank() || !designNames.add(d.name())) {
        found.add("Every design needs a name of its own. \"%s\" is empty or used twice".formatted(d.name()));
      }
    }
    if (places.stream().anyMatch(p -> p.design() < 0 || p.design() >= designs.size())) {
      found.add("A place has a design that does not exist");
      return found;
    }
    var used = new HashSet<Integer>();
    for (Place p : places) {
      Design d = designs.get(p.design());
      if (p.sensors().stream().anyMatch(s -> s < 0 || s >= sensors.size())
          || p.motors().stream().anyMatch(m -> m < 0 || m >= motors.size())) {
        found.add("\"%s\" has a sensor or motor that the robot does not have".formatted(p.name()));
        return found;
      }
      for (int m : p.motors()) {
        if (!used.add(m)) {
          found.add("The motor \"%s\" is in two places".formatted(motors.get(m)));
        }
      }
      if (new HashSet<>(p.sensors()).size() < p.sensors().size()) {
        found.add("\"%s\" has the same sensor twice".formatted(p.name()));
      }
      if (d.coupling() && !p.motors().isEmpty()) {
        found.add("\"%s\" is a coupling and can have no motors".formatted(p.name()));
      }
      Place first = places.stream().filter(o -> o.design() == p.design()).findFirst().orElseThrow();
      if (first.sensors().size() != p.sensors().size() || first.motors().size() != p.motors().size()) {
        found.add(
            "\"%s\" and \"%s\" share the design \"%s\", so they need equally many sensors and motors"
                .formatted(first.name(), p.name(), d.name()));
      }
    }
    for (int m = 0; m < motors.size(); m++) {
      if (!used.contains(m)) {
        found.add("The motor \"%s\" is in no module, so it would never move".formatted(motors.get(m)));
      }
    }
    var pairs = new HashSet<Set<Integer>>();
    for (Connection c : connections) {
      if (c.one() < 0 || c.other() < 0 || c.one() >= places.size() || c.other() >= places.size()
          || c.one() == c.other()) {
        found.add("A connection needs two different places");
        return found;
      }
      String names = "\"%s\" and \"%s\"".formatted(places.get(c.one()).name(), places.get(c.other()).name());
      if (!pairs.add(Set.of(c.one(), c.other()))) {
        found.add(names + " are connected twice");
      }
      if (c.there() < 0 || c.back() < 0) {
        found.add("The number of signals between " + names + " is below 0");
      }
      if (!c.weights().isEmpty() && c.weights().size() != c.there() + c.back()) {
        found.add("The signals between " + names + " need one weight each");
      }
      if (coupling(c.one()) && coupling(c.other())) {
        found.add(names + " are both couplings. Connect them over a module");
      }
    }
    for (int d = 0; found.isEmpty() && d < designs.size(); d++) {
      Genome start = designs.get(d).start();
      if (start != null && !shape(d).fits(start)) {
        found.add("The network of \"%s\" does not fit its sensors, motors and signals".formatted(designs.get(d).name()));
      }
    }
    return found;
  }

  /** @throws IllegalArgumentException with the first problem */
  void check(Spec spec) {
    List<String> problems = problems();
    if (!problems.isEmpty()) {
      throw new IllegalArgumentException("modules: " + problems.getFirst());
    }
    if (!sensors.equals(names(spec.sensors())) || !motors.equals(names(spec.motors()))) {
      throw new IllegalArgumentException(
          "modules: the plan is for another robot. It has the sensors %s and the motors %s, but this one has %s and %s"
              .formatted(sensors, motors, names(spec.sensors()), names(spec.motors())));
    }
  }

  public static List<String> names(List<Channel> channels) {
    return channels.stream().map(Channel::name).toList();
  }

  boolean coupling(int place) {
    return designs.get(places.get(place).design()).coupling();
  }

  /**
   * The neurons that every network of a design has, in this order; hidden ones come after them.
   *
   * @param motors 0 for a coupling
   * @param in neurons for signals that come from outside. In a coupling: those of its neighbours that it writes to
   * @param out neurons for signals that go outside. In a coupling: those of its neighbours that it reads
   */
  record Shape(boolean coupling, int sensors, int motors, int in, int out) {
    int fixed() {
      return sensors + motors + in + out;
    }

    int firstIn() {
      return sensors + motors;
    }

    int firstOut() {
      return sensors + motors + in;
    }

    boolean fits(Genome genome) {
      return genome.neurons().size() >= fixed();
    }

    /** Whether evolution may add synapses from this neuron. */
    boolean sends(int neuron) {
      return coupling || neuron < firstOut() || neuron >= fixed();
    }

    /** Whether evolution may add synapses to this neuron. */
    boolean receives(int neuron) {
      return neuron >= sensors && (neuron < firstIn() || neuron >= firstOut()) != coupling || neuron >= fixed();
    }

    /** How many weights and biases there are without hidden neurons. */
    int values() {
      int senders = 0;
      int receivers = 0;
      for (int i = 0; i < fixed(); i++) {
        senders += sends(i) ? 1 : 0;
        receivers += receives(i) ? 1 : 0;
      }
      return senders * receivers + (coupling ? 0 : motors + in + out);
    }
  }

  /** The largest number of signals over all places of the design, because all have the same neurons. */
  Shape shape(int design) {
    int sensorCount = 0;
    int motorCount = 0;
    int in = 0;
    int out = 0;
    for (int p = 0; p < places.size(); p++) {
      if (places.get(p).design() == design) {
        sensorCount = places.get(p).sensors().size();
        motorCount = places.get(p).motors().size();
        in = Math.max(in, signals(p, true));
        out = Math.max(out, signals(p, false));
      }
    }
    return new Shape(designs.get(design).coupling(), sensorCount, motorCount, in, out);
  }

  /** How many signals this place gets from its neighbours, or gives them. In a coupling it is the other way round. */
  int signals(int place, boolean in) {
    boolean arriving = in != coupling(place);
    int sum = 0;
    for (Connection c : connections) {
      if (c.one() == place) {
        sum += arriving ? c.back() : c.there();
      } else if (c.other() == place) {
        sum += arriving ? c.there() : c.back();
      }
    }
    return sum;
  }

  /** Weights and biases that evolution has to find if there are no hidden neurons. */
  public int values() {
    int sum = 0;
    for (int d = 0; d < designs.size(); d++) {
      int design = d;
      if (designs.get(d).evolve() && places.stream().anyMatch(p -> p.design() == design)) {
        sum += shape(d).values();
      }
    }
    return sum + links();
  }

  /** How many signals go directly from one module to another. Each has a weight. */
  int links() {
    return connections.stream()
        .filter(c -> !coupling(c.one()) && !coupling(c.other()))
        .mapToInt(c -> c.there() + c.back())
        .sum();
  }

  /** The same plan with other first networks, one per design. */
  public ModulePlan withStarts(List<Genome> networks) {
    var changed = new ArrayList<Design>();
    for (int i = 0; i < designs.size(); i++) {
      Design d = designs.get(i);
      changed.add(new Design(d.name(), d.coupling(), d.evolve(), d.swap(), networks.get(i)));
    }
    return new ModulePlan(sensors, motors, changed, places, connections, freedom);
  }
}
