package nmode.donnington;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * What is special about one experiment: the robot, what counts as good, and settings that fit. Write a class that extends
 * this one in a file of its own; NMODE compiles it when it needs it, see {@link Experiments}.
 *
 * <pre>
 * class Avoid extends Experiment {
 *   Avoid() {
 *     robot("vehicle.json");
 *     seconds(30);
 *     parameters("speed", 1, "nearest", 0.5);
 *   }
 *
 *   List&lt;Sensor> eyes = sensors("eye *");
 *   Sensor left = sensor("left wheel"), right = sensor("right wheel");
 *   double sum;
 *
 *   protected void step(double[] p) {
 *     double nearest = eyes.stream().mapToDouble(Sensor::now).max().orElse(0);
 *     sum += p[0] * (left.now() + right.now()) / 2 - p[1] * nearest;
 *   }
 *
 *   protected double score(double[] p) { return sum / steps(); }
 * }
 * </pre>
 *
 * <p>Every trial gets a new object, so nothing has to be reset. NMODE also makes one before there is a robot, only to read
 * the settings; its sensors all show 0. Everything except {@link #now}, {@link #steps}, {@link #time} and {@link #stop}
 * belongs into the constructor or to the fields, not into {@code step}.
 *
 * <p>In names, a star stands for any text, and round and square brackets mean the same as in regular expressions: {@code
 * "(left|right) [123]"}.
 */
public abstract class Experiment {
  /** Only {@link ExperimentTask} makes experiments, and hands this over. */
  static final ScopedValue<Setup> SETUP = ScopedValue.newInstance();

  private final Setup setup;

  protected Experiment() {
    if (!SETUP.isBound()) {
      throw new IllegalStateException("Only NMODE can make an experiment");
    }
    setup = SETUP.get();
  }

  /**
   * After every step of the network.
   *
   * @param p the present values of {@link #parameters}, in the same order
   */
  protected abstract void step(double[] p);

  /** Once, at the end of the trial: how good it was. More is better. */
  protected abstract double score(double[] p);

  // ---- Settings

  /** The YARS file, next to the file of the experiment or with a full path. */
  protected final void robot(String file) {
    setup.beginning("robot");
    setup.robot = file;
  }

  /** How long a trial lasts. Normally 30 s. */
  protected final void seconds(double time) {
    setup.beginning("seconds");
    setup.seconds = time;
  }

  /**
   * Any number of values that can be changed without changing this file, also during a run: a name, its standard value, the
   * next name and so on. After a value, a text can explain it; the window shows it.
   *
   * @return the present values, the same as {@code step} gets, for what needs them already in the constructor
   */
  protected final double[] parameters(Object... namesAndValues) {
    setup.beginning("parameters");
    int i = 0;
    while (i < namesAndValues.length) {
      if (i + 1 >= namesAndValues.length
          || !(namesAndValues[i] instanceof String name)
          || !(namesAndValues[i + 1] instanceof Number value)) {
        throw new IllegalArgumentException(
            "parameters needs a name, then a number, then an explanation if you like: parameters(\"speed\", 1, \"near\", 0.5, \"Points lost near a wall\")");
      }
      i += 2;
      // A text with no number after it explains the one before.
      boolean explained =
          i < namesAndValues.length
              && namesAndValues[i] instanceof String
              && (i + 1 == namesAndValues.length || namesAndValues[i + 1] instanceof String);
      String text = explained ? (String) namesAndValues[i++] : "";
      if (setup.parameters.put(name, new Setup.Weight(value.doubleValue(), text)) != null) {
        throw new IllegalArgumentException("parameters has \"" + name + "\" twice");
      }
    }
    return setup.given == null ? setup.parameters.values().stream().mapToDouble(Setup.Weight::value).toArray() : setup.given.clone();
  }

  /** A standard value for this experiment of a setting of the evolution, for example {@code "populationSize", 80}. */
  protected final void evolution(String setting, Object value) {
    setup.beginning("evolution");
    setup.evolution.put(setting, value.toString());
  }

  /**
   * Parts of the robot that share a network, one text for each network: "leg *" is one network for leg 1, leg 2 and so on;
   * "front *", "rear *" are two, each for the left and the right side. Here a star stands for one word.
   */
  protected final void modules(String... patterns) {
    setup.beginning("modules");
    setup.modules.addAll(List.of(patterns));
  }

  /** What describes the behaviour in the window, see {@link Measure}: "Way = distance (body position *) 0..5". */
  protected final void measures(String text) {
    setup.beginning("measures");
    setup.measures = text;
  }

  /**
   * The same with something calculated: one more axis for the picture of the behaviours. The first two, those from here before
   * those of {@link #measures}, also make the classes for the setting "ways".
   *
   * @param from the lowest value of the axis
   * @param to the highest one
   * @param value asked once, at the end of a trial
   */
  protected final void behaviour(String name, double from, double to, DoubleSupplier value) {
    setup.beginning("behaviour");
    if (!(from < to)) {
      throw new IllegalArgumentException("behaviour \"" + name + "\": the axis must go from a lower to a higher number");
    }
    setup.behaviours.add(new Setup.Behaviour(new Trait(name, from, to, false), value));
  }

  /**
   * The motors get random commands for this long before the trial begins, others in every trial. So a network has to cope with
   * different starts.
   */
  protected final void randomStart(double seconds) {
    setup.beginning("randomStart");
    setup.randomStart = seconds;
  }

  // ---- What the network sees

  /** Only these sensors, in this order. Without {@code inputs} and {@code input}, all that have limits. */
  protected final void inputs(String... names) {
    setup.beginning("inputs");
    for (String name : names) {
      for (Sensor s : sensors(name)) {
        if (setup.sensors != null) {
          Channel channel = setup.sensors.get(s.number);
          if (Setup.withoutLimits(channel)) {
            throw new IllegalArgumentException(
                "the sensor \"%s\" has no limits, so the network would see almost nothing. Say which values are usual: input(\"%s\", -1, 1, sensor(\"%s\")::now)"
                    .formatted(channel.name(), channel.name(), channel.name()));
          }
          setup.inputs.add(new Setup.Input(channel, s::now));
        }
      }
    }
  }

  /**
   * Something calculated, for example how far the hand is from the cube.
   *
   * @param from what the network sees as its lowest value
   * @param to what it sees as its highest one
   */
  protected final void input(String name, double from, double to, DoubleSupplier value) {
    setup.beginning("input");
    setup.inputs.add(new Setup.Input(new Channel(name, from, to), value));
  }

  // ---- What there is

  /** A sensor or a motor. */
  public static final class Sensor {
    private final Setup setup;
    private final boolean motor;
    final int number;

    Sensor(Setup setup, boolean motor, int number) {
      this.setup = setup;
      this.motor = motor;
      this.number = number;
    }

    /** The present value in the units of YARS; of a motor, its last command. */
    public double now() {
      double[] values = motor ? setup.commands : setup.now;
      return number < 0 || values == null ? 0 : values[number];
    }

    /** Above 0.5, for contacts. */
    public boolean on() {
      return now() > 0.5;
    }

    Channel channel() {
      return (motor ? setup.motors : setup.sensors).get(number);
    }

    public String name() {
      return number < 0 ? "" : channel().name();
    }

    @Override
    public String toString() {
      return name();
    }
  }

  protected final Sensor sensor(String name) {
    return one(sensors(name), name);
  }

  /** All sensors with such a name, in the order of the robot. */
  protected final List<Sensor> sensors(String pattern) {
    return find(false, pattern);
  }

  protected final Sensor motor(String name) {
    return one(motors(name), name);
  }

  protected final List<Sensor> motors(String pattern) {
    return find(true, pattern);
  }

  private static Sensor one(List<Sensor> found, String name) {
    if (found.size() > 1) {
      throw new IllegalArgumentException("\"%s\" is not only one: %s".formatted(name, found));
    }
    return found.getFirst();
  }

  private List<Sensor> find(boolean motor, String pattern) {
    setup.beginning(motor ? "motors" : "sensors");
    if (setup.sensors == null) {
      return new Setup.Any(new Sensor(setup, motor, -1));
    }
    List<Channel> all = motor ? setup.motors : setup.sensors;
    return Setup.find(motor ? "motor" : "sensor", pattern, all).stream().map(i -> new Sensor(setup, motor, i)).toList();
  }

  // ---- During a trial

  /** Steps of the network since the start. In {@code score} at least 1. */
  protected final int steps() {
    return Math.max(1, setup.steps);
  }

  /** Seconds since the start. */
  protected final double time() {
    return setup.steps / setup.stepsPerSecond;
  }

  /** Ends the trial after this step, for example after a fall. */
  protected final void stop() {
    setup.stopped = true;
  }

  // ---- Building blocks

  /** Goes along with a trial by itself; ask for the {@link #value} in {@code score}. */
  public abstract static class Meter {
    Meter() {}

    /** The sensors have their first values. */
    void start() {}

    abstract void add();

    public abstract double value();
  }

  /**
   * One of the calculations of {@link Calculation}, for example {@code meter("rhythm", "body position 3")}.
   *
   * @param names each may be a pattern
   */
  protected final Meter meter(String calculation, String... names) {
    setup.beginning("meter");
    Calculation chosen = Calculation.named(calculation);
    List<Sensor> of = Arrays.stream(names).flatMap(n -> sensors(n).stream()).toList();
    return add(new Setup.Calculated(setup, chosen, setup.sensors == null ? List.of() : of));
  }

  /**
   * How well the robot walks, see {@link Walk}.
   *
   * @param position along the track, in metres; with - in front if it becomes smaller on the way
   */
  protected final Walk walk(String position) {
    boolean backwards = position.startsWith("-");
    return (Walk) add(new Walk(setup, sensor(backwards ? position.substring(1) : position), backwards));
  }

  /**
   * Morphological computation, MC_W: how much the body itself decides on what comes next, and not the commands. 0: only the
   * commands do. 1: the most that is possible with so many bins. Zahedi and Ay, Entropy 15 (2013).
   *
   * @param world sensors that describe the state of the body, with limits
   * @param bins for each sensor and motor
   */
  protected final Meter morphology(List<Sensor> world, List<Sensor> commands, int bins) {
    setup.beginning("morphology");
    return add(new Morphology(setup.sensors == null ? List.of() : new ArrayList<>(world), commands, bins));
  }

  private Meter add(Meter meter) {
    setup.meters.add(meter);
    return meter;
  }
}
