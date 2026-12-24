package nmode.wallingford;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;

/**
 * A plan that a person is changing. Any state is allowed on the way; {@link ModulePlan#problems} says what is missing.
 *
 * <p>If a design already has a network, it stays as far as possible: its neurons follow their sensors, motors and
 * signals, and only what has lost its place goes.
 */
public final class PlanEditor {
  /** A network that can be built in at several places. */
  public static final class Design {
    private String name;
    private final boolean coupling;
    private boolean evolve = true;
    private boolean swap = true;
    private Genome start;

    private Design(String name, boolean coupling) {
      this.name = name;
      this.coupling = coupling;
    }

    public String name() {
      return name;
    }

    public boolean coupling() {
      return coupling;
    }

    public boolean evolve() {
      return evolve;
    }

    /** Whether parents may exchange it. */
    public boolean swap() {
      return swap;
    }

    /** The network that the evolution begins with, or null for an empty one. */
    public Genome start() {
      return start;
    }
  }

  /** Where a design is built in. Its position goes from 0 to 1, to the right and up. */
  public static final class Place {
    private String name;
    private Design design;
    private final List<String> sensors = new ArrayList<>();
    private final List<String> motors = new ArrayList<>();
    private boolean mirrored;
    private double x;
    private double y;

    private Place(String name, Design design, double x, double y) {
      this.name = name;
      this.design = design;
      this.x = x;
      this.y = y;
    }

    public String name() {
      return name;
    }

    public Design design() {
      return design;
    }

    public List<String> sensors() {
      return Collections.unmodifiableList(sensors);
    }

    public List<String> motors() {
      return Collections.unmodifiableList(motors);
    }

    public double x() {
      return x;
    }

    public double y() {
      return y;
    }
  }

  /** Two places that exchange signals. */
  public static final class Link {
    private final Place one;
    private final Place other;
    private int there = 1;
    private int back = 1;
    private final List<Double> weightsThere = new ArrayList<>();
    private final List<Double> weightsBack = new ArrayList<>();

    private Link(Place one, Place other) {
      this.one = one;
      this.other = other;
    }

    public Place one() {
      return one;
    }

    public Place other() {
      return other;
    }

    public int there() {
      return there;
    }

    public int back() {
      return back;
    }

    private void set(int newThere, int newBack, List<Double> weights) {
      there = newThere;
      back = newBack;
      weightsThere.addAll(weights.isEmpty() ? List.of() : weights.subList(0, there));
      weightsBack.addAll(weights.isEmpty() ? List.of() : weights.subList(there, there + back));
    }

    /** Signals that are new have the weight 0, so they change nothing at first. */
    private List<Double> weights() {
      var all = new ArrayList<Double>();
      for (int k = 0; k < there; k++) {
        all.add(k < weightsThere.size() ? weightsThere.get(k) : 0);
      }
      for (int k = 0; k < back; k++) {
        all.add(k < weightsBack.size() ? weightsBack.get(k) : 0);
      }
      return all.stream().allMatch(w -> w == 0) ? List.of() : all;
    }
  }

  /** What a plan can begin with. */
  public enum Proposal {
    EMPTY("Empty"),
    ONE("All alike"),
    PAIRS("Pairs"),
    ALL("All different");

    public final String label;

    Proposal(String label) {
      this.label = label;
    }
  }

  private static final Set<String> SIDES = Set.of("left", "right");
  private static final List<Set<String>> ROWS =
      List.of(Set.of("front", "fore"), Set.of("centre", "center", "middle", "mid"), Set.of("rear", "hind", "back"));

  private static final Set<String> NUMBERS =
      Set.of("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth");

  private List<String> sensors;
  private List<String> motors;
  private final List<Place> places = new ArrayList<>();
  private final List<Link> links = new ArrayList<>();
  private ModulePlan.Freedom freedom = ModulePlan.Freedom.STANDARD;

  private PlanEditor(List<String> sensors, List<String> motors) {
    this.sensors = List.copyOf(sensors);
    this.motors = List.copyOf(motors);
  }

  /** Goes on with a plan. */
  public static PlanEditor of(ModulePlan plan) {
    var editor = new PlanEditor(plan.sensors(), plan.motors());
    editor.freedom = plan.freedom();
    var designs = new ArrayList<Design>();
    for (ModulePlan.Design d : plan.designs()) {
      var design = new Design(d.name(), d.coupling());
      design.evolve = d.evolve();
      design.swap = d.swap();
      design.start = d.start();
      designs.add(design);
    }
    for (ModulePlan.Place p : plan.places()) {
      var place = new Place(p.name(), designs.get(p.design()), p.x(), p.y());
      place.mirrored = p.mirrored();
      p.sensors().forEach(s -> place.sensors.add(plan.sensors().get(s)));
      p.motors().forEach(m -> place.motors.add(plan.motors().get(m)));
      editor.places.add(place);
    }
    for (ModulePlan.Connection c : plan.connections()) {
      var link = new Link(editor.places.get(c.one()), editor.places.get(c.other()));
      link.set(c.there(), c.back(), c.weights());
      editor.links.add(link);
    }
    editor.intoThePicture();
    return editor;
  }

  /** Old files have their own units, and there the robot can be seen from below. */
  private void intoThePicture() {
    if (places.stream().allMatch(p -> p.x >= 0 && p.x <= 1 && p.y >= 0 && p.y <= 1)) {
      return;
    }
    double left = places.stream().filter(p -> words(p.name).contains("left")).mapToDouble(p -> p.x).average().orElse(0);
    double right = places.stream().filter(p -> words(p.name).contains("right")).mapToDouble(p -> p.x).average().orElse(0);
    if (left > right) {
      places.forEach(p -> p.x = -p.x);
    }
    spread(p -> p.x, (p, v) -> p.x = v);
    spread(p -> p.y, (p, v) -> p.y = v);
  }

  private interface Setter {
    void set(Place place, double value);
  }

  private void spread(Function<Place, Double> value, Setter set) {
    double min = places.stream().mapToDouble(value::apply).min().orElse(0);
    double max = places.stream().mapToDouble(value::apply).max().orElse(1);
    for (Place p : places) {
      set.set(p, max == min ? 0.5 : 0.14 + 0.72 * (value.apply(p) - min) / (max - min));
    }
  }

  // ---- Proposals

  private static List<String> words(String name) {
    return List.of(name.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"));
  }

  private static boolean row(String word) {
    return ROWS.stream().anyMatch(r -> r.contains(word));
  }

  /** "front left" for "sensor front left knee", empty if the name says nothing about a position. */
  private static String limb(String name) {
    List<String> words = words(name);
    // "rear" alone can also be a part of the body.
    return words.stream().anyMatch(SIDES::contains)
        ? String.join(" ", words.stream().filter(w -> SIDES.contains(w) || row(w)).toList())
        : "";
  }

  /** The name of a sensor or motor without its position: "sensor knee" for "sensor front left knee". */
  public static String withoutPosition(String name) {
    return limb(name).isEmpty()
        ? name
        : String.join(
            " ",
            List.of(name.split(" ")).stream()
                .filter(w -> !SIDES.contains(w.toLowerCase(Locale.ROOT)) && !row(w.toLowerCase(Locale.ROOT)))
                .toList());
  }

  /**
   * Parts with the same network, see {@link nmode.donnington.Experiment#modules}. One design for each pattern, in which a star
   * stands for one word, and one place for each part of the robot that is like it. What is in no part becomes the body.
   */
  public static PlanEditor propose(List<String> sensors, List<String> motors, List<String> patterns) {
    var editor = new PlanEditor(sensors, motors);
    var designs = new HashMap<String, Place>();
    for (String pattern : patterns) {
      Pattern form = form(pattern);
      var parts = new LinkedHashMap<String, Place>();
      for (String m : motors) {
        String part = part(form, m);
        if (part != null && editor.places.stream().noneMatch(p -> p.motors.contains(m))) {
          parts.computeIfAbsent(part, l -> new Place(l, null, 0.5, 0.5)).motors.add(m);
        }
      }
      if (parts.isEmpty()) {
        throw new IllegalArgumentException("modules: no motor is like \"%s\". Known: %s".formatted(pattern, motors));
      }
      for (String s : sensors) {
        Place place = parts.get(part(form, s));
        if (place != null) {
          place.sensors.add(s);
        }
      }
      for (Place p : parts.values()) {
        String name = capital((pattern.replace("*", " ").strip() + " module").strip().replaceAll("\\s+", " "));
        Place first = designs.get(name);
        if (first != null && !alike(first, p, form)) {
          name = capital(p.name + " module"); // Built differently, so it needs a network of its own.
          first = null;
        }
        if (first == null) {
          p.design = new Design(name, false);
          designs.put(name, p);
        } else {
          p.design = first.design;
          sort(p.sensors, first.sensors, form);
          sort(p.motors, first.motors, form);
        }
        editor.places.add(p);
      }
    }
    int count = editor.places.size();
    for (int i = 0; i < count; i++) {
      Place p = editor.places.get(i);
      List<String> words = words(p.name);
      boolean sides = words.stream().anyMatch(SIDES::contains);
      double angle = 2 * Math.PI * i / count;
      p.x = sides ? words.contains("left") ? 0.14 : 0.86 : 0.5 + 0.36 * Math.sin(angle);
      p.y = 0.5 + 0.36 * Math.cos(angle);
      if (sides) {
        List<Integer> rows = editor.places.stream().map(o -> rowOf(o.name)).distinct().sorted().toList();
        p.y = rows.size() == 1 ? 0.5 : 0.86 - 0.72 * rows.indexOf(rowOf(p.name)) / (rows.size() - 1);
      }
    }
    List<String> left = editor.freeMotors();
    if (!left.isEmpty()) {
      var body = new Place("body", new Design("Body", false), 0.5, 0.14);
      body.sensors.addAll(editor.freeSensors());
      body.motors.addAll(left);
      editor.places.add(body);
    }
    editor.addRhythm();
    return editor;
  }

  private static Pattern form(String pattern) {
    String words =
        Arrays.stream(pattern.strip().split("\\s+")).map(w -> w.equals("*") ? "[A-Za-z0-9]+" : Pattern.quote(w)).collect(Collectors.joining("[^A-Za-z0-9]+"));
    return Pattern.compile("(?<![A-Za-z0-9])" + words + "(?![A-Za-z0-9])", Pattern.CASE_INSENSITIVE);
  }

  /** The name of the part of the robot to which this sensor or motor belongs, or null. */
  private static String part(Pattern form, String name) {
    var found = form.matcher(name);
    return found.find() ? found.group().toLowerCase(Locale.ROOT) : null;
  }

  private static List<String> without(List<String> names, Pattern form) {
    return names.stream().map(n -> form.matcher(n).replaceFirst("").strip()).toList();
  }

  private static boolean alike(Place one, Place other, Pattern form) {
    return new HashSet<>(without(one.sensors, form)).equals(new HashSet<>(without(other.sensors, form)))
        && new HashSet<>(without(one.motors, form)).equals(new HashSet<>(without(other.motors, form)));
  }

  /** So that the same knee comes at the same input of the shared network. */
  private static void sort(List<String> names, List<String> model, Pattern form) {
    List<String> order = without(model, form);
    names.sort(Comparator.comparingInt(n -> order.indexOf(form.matcher(n).replaceFirst("").strip())));
  }

  /**
   * "leg *" for a robot with leg 1, leg 2 and so on, "*" for one with a first, a second and a third part. Empty if the motors
   * are not numbered in this way, or if the parts have different numbers of motors.
   */
  static List<String> numbered(List<String> motors) {
    var patterns = new LinkedHashSet<String>();
    var parts = new HashMap<String, Integer>();
    for (String m : motors) {
      List<String> words = List.of(m.strip().split("\\s+"));
      int at = 0;
      while (at < words.size() && !NUMBERS.contains(words.get(at).toLowerCase(Locale.ROOT)) && !words.get(at).matches("[0-9]+")) {
        at++;
      }
      if (at == words.size()) {
        return List.of();
      }
      patterns.add((String.join(" ", words.subList(0, at)) + " *").strip());
      parts.merge(String.join(" ", words.subList(0, at + 1)), 1, Integer::sum);
    }
    boolean equal = parts.values().stream().distinct().count() == 1;
    return equal && parts.size() > 1 && parts.values().iterator().next() > 1 ? List.copyOf(patterns) : List.of();
  }

  private void addRhythm() {
    if (places.size() > 1) {
      var rhythm = new Place("rhythm", new Design("Rhythm", true), 0.5, 0.5);
      List<Place> modules = List.copyOf(places);
      places.add(rhythm);
      modules.forEach(p -> links.add(new Link(rhythm, p)));
    }
  }

  /**
   * Finds the parts of the robot by the words left, right, front, centre and rear in the names, or by numbers, like leg 1 and
   * leg 2.
   */
  public static PlanEditor propose(List<String> sensors, List<String> motors, Proposal proposal) {
    var editor = new PlanEditor(sensors, motors);
    if (proposal == Proposal.EMPTY) {
      return editor;
    }
    List<String> numbered = numbered(motors);
    if (!numbered.isEmpty()) {
      PlanEditor parts = propose(sensors, motors, numbered);
      if (proposal == Proposal.ALL) {
        parts.places.stream().filter(p -> !p.design.coupling).forEach(p -> p.design = new Design(capital(p.name + " module"), false));
      }
      return parts;
    }
    var limbs = new LinkedHashMap<String, Place>();
    for (String m : motors) {
      limbs.computeIfAbsent(limb(m), l -> new Place(l, null, 0.5, 0.5)).motors.add(m);
    }
    Place rest = limbs.remove("");
    for (String s : sensors) {
      Place limb = limbs.get(limb(s));
      if (limb != null) {
        limb.sensors.add(s);
      } else if (rest != null) {
        rest.sensors.add(s);
      }
    }
    var rows = new ArrayList<Integer>();
    limbs.keySet().forEach(l -> rows.add(rowOf(l)));
    List<Integer> order = rows.stream().distinct().sorted().toList();
    var designs = new HashMap<String, Place>();
    if (!limbs.isEmpty()) {
      // Also for different designs, so that evolution can make one out of two.
      Place model = limbs.values().iterator().next();
      limbs.values().stream().filter(p -> p.sensors.size() == model.sensors.size()).forEach(p -> sortLike(p.sensors, model.sensors));
      limbs.values().stream().filter(p -> p.motors.size() == model.motors.size()).forEach(p -> sortLike(p.motors, model.motors));
    }
    for (Place p : limbs.values()) {
      List<String> words = words(p.name);
      String noun = limbs.size() > 2 ? "leg" : "side";
      String shared =
          switch (proposal) {
            case ONE -> noun;
            case PAIRS -> (String.join(" ", words.stream().filter(w -> !SIDES.contains(w)).toList()) + " " + noun).strip();
            default -> p.name + " " + noun;
          };
      Place first = designs.get(shared);
      if (first != null && (first.sensors.size() != p.sensors.size() || first.motors.size() != p.motors.size())) {
        shared = p.name + " " + noun; // Built differently, so it needs a network of its own.
        first = null;
      }
      if (first == null) {
        p.design = new Design(capital(shared), false);
        designs.put(shared, p);
      } else {
        p.design = first.design;
        sortLike(p.sensors, first.sensors);
        sortLike(p.motors, first.motors);
      }
      boolean left = words.contains("left");
      p.mirrored = !left && p != designs.get(shared);
      p.x = left ? 0.14 : 0.86;
      int row = order.indexOf(rowOf(p.name));
      p.y = order.size() == 1 ? 0.5 : 0.86 - 0.72 * row / (order.size() - 1);
      editor.places.add(p);
    }
    if (rest != null) {
      boolean alone = limbs.isEmpty();
      rest.name = alone ? "robot" : "body";
      rest.design = new Design(alone ? "Controller" : "Body", false);
      rest.y = alone ? 0.5 : 0.14;
      editor.places.add(rest);
    }
    editor.addRhythm();
    return editor;
  }

  private static int rowOf(String limb) {
    for (int i = 0; i < ROWS.size(); i++) {
      if (words(limb).stream().anyMatch(ROWS.get(i)::contains)) {
        return i;
      }
    }
    return -1;
  }

  /** So that the same knee comes at the same input of the shared network. */
  private static void sortLike(List<String> names, List<String> model) {
    List<String> order = model.stream().map(PlanEditor::withoutPosition).toList();
    if (names.stream().map(PlanEditor::withoutPosition).allMatch(order::contains)) {
      names.sort(Comparator.comparingInt(n -> order.indexOf(withoutPosition(n))));
    }
  }

  private static String capital(String text) {
    return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
  }

  // ---- What there is

  public List<Place> places() {
    return Collections.unmodifiableList(places);
  }

  public List<Link> links() {
    return Collections.unmodifiableList(links);
  }

  /** What evolution may do with the plan. */
  public ModulePlan.Freedom freedom() {
    return freedom;
  }

  public void setFreedom(ModulePlan.Freedom value) {
    freedom = value;
  }

  /** All designs that have a place, in the order of the places. */
  public List<Design> designs() {
    return places.stream().map(p -> p.design).distinct().toList();
  }

  public List<Place> places(Design design) {
    return places.stream().filter(p -> p.design == design).toList();
  }

  /** Sensors in no module. They are not used. */
  public List<String> freeSensors() {
    return sensors.stream().filter(s -> places.stream().noneMatch(p -> p.sensors.contains(s))).toList();
  }

  /** Motors in no module. A run cannot start with them. */
  public List<String> freeMotors() {
    return motors.stream().filter(m -> places.stream().noneMatch(p -> p.motors.contains(m))).toList();
  }

  public ModulePlan plan() {
    List<Design> designs = designs();
    return new ModulePlan(
        sensors, motors,
        designs.stream().map(d -> new ModulePlan.Design(d.name, d.coupling, d.evolve, d.swap, d.start)).toList(),
        places.stream()
            .map(
                p ->
                    new ModulePlan.Place(
                        p.name, designs.indexOf(p.design), p.sensors.stream().map(sensors::indexOf).toList(),
                        p.motors.stream().map(motors::indexOf).toList(), p.mirrored, p.x, p.y))
            .toList(),
        links.stream()
            .map(l -> new ModulePlan.Connection(
                places.indexOf(l.one), places.indexOf(l.other), l.there, l.back, l.weights()))
            .toList(),
        freedom);
  }

  // ---- Changes

  private String unused(String name, List<String> taken) {
    String free = name;
    for (int i = 2; taken.contains(free); i++) {
      free = name + " " + i;
    }
    return free;
  }

  /** A new design with one place. */
  public Place add(boolean coupling) {
    String name = unused(coupling ? "Coupling" : "Module", designs().stream().map(d -> d.name).toList());
    var place =
        new Place(
            unused(coupling ? "coupling" : "module", places.stream().map(p -> p.name).toList()), new Design(name, coupling),
            0.5, coupling ? 0.3 : 0.7);
    places.add(place);
    return place;
  }

  public void remove(Place place) {
    change(
        () -> {
          places.remove(place);
          links.removeIf(l -> l.one == place || l.other == place);
        });
  }

  public void move(Place place, double x, double y) {
    place.x = Math.clamp(x, 0, 1);
    place.y = Math.clamp(y, 0, 1);
  }

  public void rename(Place place, String name) {
    place.name = name.strip();
  }

  public void rename(Design design, String name) {
    design.name = name.strip();
  }

  public void setEvolve(Design design, boolean on) {
    design.evolve = on;
  }

  public void setSwap(Design design, boolean on) {
    design.swap = on;
  }

  /** @throws IllegalArgumentException if it does not fit the sensors, motors and signals of the design */
  public void setStart(Design design, Genome network) {
    if (network != null && !fits(design, network)) {
      throw new IllegalArgumentException("This network has other sensors, motors or signals than \"" + design.name + "\"");
    }
    design.start = network;
  }

  /** Whether the network has as many sensors and other fixed neurons as the design. */
  public boolean fits(Design design, Genome network) {
    ModulePlan.Shape shape = plan().shape(designs().indexOf(design));
    return network.count(NeuronType.INPUT) == shape.sensors()
        && network.count(NeuronType.OUTPUT) == shape.fixed() - shape.sensors();
  }

  /** The place gets the network of this design. */
  public void share(Place place, Design design) {
    if (design.coupling != place.design.coupling) {
      throw new IllegalArgumentException("A coupling and a module cannot share a design");
    }
    change(() -> place.design = design);
  }

  /** The place gets a design of its own, which begins as a copy of the shared one. */
  public Design separate(Place place) {
    var own = new Design(unused(place.design.name, designs().stream().map(d -> d.name).toList()), place.design.coupling);
    own.evolve = place.design.evolve;
    own.swap = place.design.swap;
    own.start = place.design.start;
    place.design = own;
    return own;
  }

  /** The sensor goes to this place. Others that use it keep it. */
  public void giveSensor(Place place, String sensor) {
    if (!place.sensors.contains(sensor)) {
      change(() -> place.sensors.add(sensor));
    }
  }

  /** The motor goes to this place, away from any other. */
  public void giveMotor(Place place, String motor) {
    if (place.design.coupling) {
      throw new IllegalArgumentException("A coupling has no motors");
    }
    change(
        () -> {
          places.forEach(p -> p.motors.remove(motor));
          place.motors.add(motor);
        });
  }

  public void take(Place place, String sensorOrMotor, boolean motor) {
    change(() -> (motor ? place.motors : place.sensors).remove(sensorOrMotor));
  }

  /** @return the new link, or the one that was there already, or null if these two cannot be connected */
  public Link connect(Place one, Place other) {
    if (one == other || one.design.coupling && other.design.coupling) {
      return null;
    }
    for (Link l : links) {
      if (l.one == one && l.other == other || l.one == other && l.other == one) {
        return l;
      }
    }
    var link = new Link(one, other);
    change(() -> links.add(link));
    return link;
  }

  public void disconnect(Link link) {
    change(() -> links.remove(link));
  }

  public void setSignals(Link link, int there, int back) {
    change(
        () -> {
          link.there = Math.max(0, there);
          link.back = Math.max(0, back);
        });
  }

  /** For another robot, or the same one with other settings: keeps what has the same name. */
  public void adapt(List<String> newSensors, List<String> newMotors) {
    change(
        () -> {
          sensors = List.copyOf(newSensors);
          motors = List.copyOf(newMotors);
          for (Place p : places) {
            p.sensors.retainAll(sensors);
            p.motors.retainAll(motors);
          }
        });
  }

  // ---- Networks follow the changes

  /** What each fixed neuron of a place is there for. */
  private List<String> meanings(Place place, ModulePlan.Shape shape) {
    var in = new ArrayList<String>();
    var out = new ArrayList<String>();
    for (Link l : links) {
      if (l.one != place && l.other != place) {
        continue;
      }
      boolean away = l.one == place;
      int gives = away ? l.there : l.back;
      int gets = away ? l.back : l.there;
      String partner = System.identityHashCode(l) + " ";
      // A coupling writes where the signals go in, and that is what it gives.
      for (int k = 0; k < (shape.coupling() ? gives : gets); k++) {
        in.add("in " + partner + k);
      }
      for (int k = 0; k < (shape.coupling() ? gets : gives); k++) {
        out.add("out " + partner + k);
      }
    }
    while (in.size() < shape.in()) {
      in.add("spare in " + in.size());
    }
    while (out.size() < shape.out()) {
      out.add("spare out " + out.size());
    }
    var all = new ArrayList<String>();
    place.sensors.forEach(s -> all.add("sensor " + s));
    place.motors.forEach(m -> all.add("motor " + m));
    all.addAll(in);
    all.addAll(out);
    return all;
  }

  private record Before(ModulePlan.Shape shape, Map<Place, List<String>> meanings) {}

  private Map<Design, Before> situation() {
    var all = new IdentityHashMap<Design, Before>();
    ModulePlan plan = plan();
    List<Design> designs = designs();
    for (Design d : designs) {
      if (d.start != null) {
        ModulePlan.Shape shape = plan.shape(designs.indexOf(d));
        var meanings = new IdentityHashMap<Place, List<String>>();
        places(d).forEach(p -> meanings.put(p, meanings(p, shape)));
        all.put(d, new Before(shape, meanings));
      }
    }
    return all;
  }

  private void change(Runnable change) {
    Map<Design, Before> before = situation();
    change.run();
    Map<Design, Before> after = situation();
    after.forEach(
        (design, now) -> {
          Before then = before.get(design);
          if (then == null) {
            return;
          }
          // The places of a design can change one after the other. The one that has the most to say counts.
          places(design).stream()
              .filter(p -> then.meanings.containsKey(p) && now.meanings.get(p).size() == now.shape.fixed())
              .filter(p -> then.meanings.get(p).size() == then.shape.fixed())
              .findFirst()
              .ifPresentOrElse(
                  p -> design.start = follow(design.start, then.meanings.get(p), now.meanings.get(p), now.shape),
                  () -> {
                    if (!Objects.equals(then.shape, now.shape)) {
                      design.start = null;
                    }
                  });
        });
  }

  /**
   * Another place of the same design may need a neuron that has no signal here. If it gets one, or loses it, the neuron
   * stays the same.
   *
   * @return the old meanings, where those that became spare or were spare have their new name
   */
  private static List<String> renamed(List<String> then, List<String> now) {
    var names = new ArrayList<>(then);
    for (String kind : List.of("in ", "out ")) {
      for (String name : now) {
        if (names.contains(name) || !name.startsWith(kind) && !name.startsWith("spare " + kind)) {
          continue;
        }
        String wanted = name.startsWith("spare") ? kind : "spare " + kind;
        for (int i = 0; i < names.size(); i++) {
          if (names.get(i).startsWith(wanted) && !now.contains(names.get(i))) {
            names.set(i, name);
            break;
          }
        }
      }
    }
    return names;
  }

  private static Genome follow(Genome old, List<String> then, List<String> now, ModulePlan.Shape shape) {
    if (then.equals(now)) {
      return old;
    }
    int[] where = new int[old.neurons().size()];
    var neurons = new ArrayList<NeuronGene>();
    List<String> before = renamed(then, now);
    for (int i = 0; i < now.size(); i++) {
      int from = before.indexOf(now.get(i));
      neurons.add(
          from >= 0 ? old.neurons().get(from) : NeuronGene.of(i < shape.sensors() ? NeuronType.INPUT : NeuronType.OUTPUT));
    }
    for (int i = 0; i < where.length; i++) {
      if (i < then.size()) {
        where[i] = now.indexOf(before.get(i));
      } else {
        where[i] = neurons.size();
        neurons.add(old.neurons().get(i));
      }
    }
    var synapses = new ArrayList<SynapseGene>();
    for (SynapseGene s : old.synapses()) {
      if (where[s.source()] >= 0 && where[s.target()] >= 0) {
        synapses.add(new SynapseGene(where[s.source()], where[s.target()], s.strength(), s.type(), s.process()));
      }
    }
    return old.with(neurons, synapses);
  }
}
