package nmode.donnington;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.IntStream;

/** What an {@link Experiment} has said about itself, and the present state of its trial. */
final class Setup {
  record Input(Channel channel, DoubleSupplier value) {}

  record Weight(double value, String text) {}

  record Behaviour(Trait trait, DoubleSupplier value) {}

  /** YARS gives sensors without limits, like positions, a range of 100000. */
  private static final double WIDEST = 10_000;

  /** Both null as long as there is no robot. */
  final List<Channel> sensors;

  final List<Channel> motors;
  final double stepsPerSecond;

  String robot = "";
  double seconds = 30;
  double randomStart;
  String measures = "";
  final Map<String, Weight> parameters = new LinkedHashMap<>();
  final Map<String, String> evolution = new LinkedHashMap<>();
  final List<String> modules = new ArrayList<>();
  final List<Input> inputs = new ArrayList<>();
  final List<Behaviour> behaviours = new ArrayList<>();
  final List<Experiment.Meter> meters = new ArrayList<>();

  /** The present values of the parameters, or null as long as nobody has set any. */
  double[] given;

  double[] now;
  double[] commands;
  int steps;
  boolean stopped;
  private boolean begun;

  /** Without a robot. */
  Setup() {
    this(null, null, 1);
  }

  Setup(List<Channel> sensors, List<Channel> motors, double stepsPerSecond) {
    this.sensors = sensors;
    this.motors = motors;
    this.stepsPerSecond = stepsPerSecond;
  }

  /** From now on only the trial counts. */
  void begin() {
    begun = true;
    if (sensors != null && inputs.isEmpty()) {
      for (int i = 0; i < sensors.size(); i++) {
        int number = i;
        if (!withoutLimits(sensors.get(i))) {
          inputs.add(new Input(sensors.get(i), () -> now[number]));
        }
      }
      if (inputs.isEmpty()) {
        throw new IllegalArgumentException("no sensor has limits. Say what the network sees, with input(name, from, to, value)");
      }
    }
  }

  /** The sensors have their first values. */
  void start() {
    meters.forEach(Experiment.Meter::start);
  }

  void beginning(String what) {
    if (begun) {
      throw new IllegalStateException(what + " belongs into the constructor of the experiment, not into step or score");
    }
  }

  static boolean withoutLimits(Channel c) {
    return c.max() - c.min() > WIDEST;
  }

  double[] seen() {
    return inputs.stream().mapToDouble(i -> i.value().getAsDouble()).toArray();
  }

  /** The numbers of all channels with such a name; at least one. */
  static List<Integer> find(String what, String pattern, List<Channel> all) {
    List<Integer> found = IntStream.range(0, all.size()).filter(i -> all.get(i).name().equals(pattern)).boxed().toList();
    if (found.isEmpty()) {
      Pattern form;
      try {
        // A star after a bracket or a point already is one of a regular expression.
        form = Pattern.compile(pattern.replaceAll("(?<![.)\\]])\\*", ".*"));
      } catch (PatternSyntaxException e) {
        throw new IllegalArgumentException("\"%s\": %s".formatted(pattern, e.getDescription()), e);
      }
      found = IntStream.range(0, all.size()).filter(i -> form.matcher(all.get(i).name()).matches()).boxed().toList();
    }
    if (found.isEmpty()) {
      throw new IllegalArgumentException(
          "the robot has no %s \"%s\". Known: %s".formatted(what, pattern, String.join(", ", all.stream().map(Channel::name).toList())));
    }
    return found;
  }

  /** Stands for sensors that are not known yet: a list with one in it, which is at every place. */
  static final class Any extends AbstractList<Experiment.Sensor> {
    private final Experiment.Sensor one;

    Any(Experiment.Sensor one) {
      this.one = one;
    }

    @Override
    public Experiment.Sensor get(int index) {
      return one;
    }

    @Override
    public int size() {
      return 1;
    }
  }

  static final class Calculated extends Experiment.Meter {
    private final Setup setup;
    private final Calculation.Collector collector;
    private final List<Experiment.Sensor> of;
    private boolean started;

    Calculated(Setup setup, Calculation calculation, List<Experiment.Sensor> of) {
      this.setup = setup;
      this.of = of;
      collector = calculation.collector();
    }

    @Override
    void start() {
      collector.start(values(), of.stream().map(Experiment.Sensor::channel).toList(), setup.stepsPerSecond);
    }

    private double[] values() {
      return of.stream().mapToDouble(Experiment.Sensor::now).toArray();
    }

    @Override
    void add() {
      collector.add(values());
      started = true;
    }

    @Override
    public double value() {
      return started ? collector.result(setup.steps / setup.stepsPerSecond) : 0;
    }
  }
}
