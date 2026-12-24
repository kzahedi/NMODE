package nmode.donnington;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A robot in the simulator YARS. Every instance starts its own YARS, so several can run at the same time; each YARS
 * looks for a free port itself. The configuration file must have exactly one robot with the controller "TCPIP".
 *
 * <p>YARS knows no fitness, so the reward is a weighted sum of sensors, for example the speeds of the wheels, minus
 * penalties. For robots with legs there is a reward for walking, see {@link Walking}. YARS cannot take a random start
 * either: every trial starts in the same way, whatever the seed.
 *
 * <p>If YARS crashes or does not answer in time, {@link #step} throws a {@link YarsException} and the next
 * {@link #reset} starts a new process.
 */
public final class Yars implements Environment {
  private static final double USUAL_FREQUENCY = 50;
  private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
  private static final List<Pattern> FREQUENCY =
      List.of(
          Pattern.compile("\"controller\"\\s*:\\s*\\{[^{}]*?\"frequency\"\\s*:\\s*\"?([0-9.]+)"),
          Pattern.compile("<controller\\b[^>]*?\\bfrequency\\s*=\\s*\"([0-9.]+)\""));
  /** Of a motor command, in the units of YARS. */
  private static final double SMALLEST_CHANGE = 0.01;

  /** The ready-made score for robots with legs. */
  private static final String WALKING = "Walking on legs";

  static final List<Parameter> PARAMETERS =
      List.of(
          Parameter.file("executable", "The program yars, usually build/bin/yars", ""),
          Parameter.file("configuration", "The YARS file with the robot; its controller must be TCPIP", ""),
          Parameter.whole("steps", "Duration in steps of the controller", 1, 1_000_000, 600),
          Parameter.text("inputs", "Sensors that the network gets, separated by commas; empty means all", ""),
          Parameter.text("reward", "Points per step: \"sensor: weight, sensor: weight\"; empty means none", ""),
          Parameter.text("penalty", "Points lost per step, as for reward, but the sign of the sensor does not matter", ""),
          Parameter.text("limits", "Ends the trial: \"sensor: limit\", if it is above the limit or below -limit", ""),
          Parameter.number("reversalPenalty", "Points lost whenever a motor command changes its direction", 0, 1e6, 0),
          Parameter.text("tolerance", "\"sensor: value\"; its penalty counts only what is beyond", ""),
          Parameter.text("forward", "Sensor with the position along the track in m, with - in front if it becomes smaller; empty means off", "")
              .in(WALKING),
          Parameter.text("sideways", "Metres lost for each metre of drift: \"sensor: weight\"", "")
              .in(WALKING),
          Parameter.text("feet", "Contact sensors of the feet, separated by commas", "")
              .in(WALKING),
          Parameter.text("joints", "Angle sensors that should move smoothly, separated by commas", "")
              .in(WALKING),
          Parameter.onOff("alternate", "Neighbouring legs should alternate; feet are given left, right, from front to back", false)
              .in(WALKING),
          Parameter.text("height", "Sensor with the height of the body in m, which should be steady; empty means off", "")
              .in(WALKING),
          Parameter.onOff("rhythm", "The height should rise and fall evenly, like a sine: every step like the one before", false)
              .in(WALKING),
          Parameter.text("tilts", "Angles of the body in degrees that should stay the same, separated by commas", "")
              .in(WALKING),
          Parameter.number("cruise", "Speed in m/s from which on more does not count; 0 means no limit", 0, 1000, 0)
              .in(WALKING),
          Parameter.whole("bounce", "Steps for which a foot still counts as on the ground after leaving it", 0, 1000, 0)
              .in(WALKING),
          Parameter.number("stride", "The full way counts only from this length of a step on, in m", 0, 1000, 0)
              .in(WALKING),
          Parameter.number("naturalness", "How much the way depends on a natural walk", 0, 1, 0)
              .in(WALKING),
          Parameter.whole("patience", "Ends the trial after this many steps without progress; 0 means never", 0, 1_000_000, 0)
              .in(WALKING),
          // With the usual limit of 256 files, YARS 0.14 ends at the 126th reset, because it leaves two open at each.
          Parameter.whole(
              "restartAfter", "Starts YARS anew after this many trials. YARS 0.14 needs 100, a repaired one can have more", 1,
              1_000_000, 100),
          Parameter.onOff("window", "Show the window of YARS", false),
          Parameter.number("timeout", "Longest wait for an answer in s", 0.1, 600, 20));

  private final Path executable;
  private final Path configuration;
  private final int maxSteps;
  private final boolean window;
  private final int maxResets;
  private final Duration timeout;

  private final Spec spec;
  private final int actuators;
  private final double stepsPerSecond;
  private final int[] inputs;
  private final double[] weights;
  private final double[] penalties;
  private final double[] limits;
  private final double reversalPenalty;
  private final double[] tolerances;
  /** Null if the settings do not say where forward is. */
  private final Walking.Settings walk;

  private Walking walking;
  private YarsProcess process;
  private YarsClient client;
  private YarsClient.Robot robot;
  private int resets;
  private int steps;
  private double[] now = {};
  private double[] lastValues;
  private double[] lastChanges;
  private boolean finished = true;
  private boolean closed;

  /** Starts YARS, because only YARS knows the sensors and motors of the robot. */
  public Yars(Values values) {
    executable = file(values, "executable");
    if (!Files.isExecutable(executable)) {
      throw new IllegalArgumentException("executable is not a program: " + executable);
    }
    configuration = RobotFile.complete(file(values, "configuration"));
    maxSteps = values.whole("steps");
    window = values.on("window");
    maxResets = values.whole("restartAfter");
    reversalPenalty = values.number("reversalPenalty");
    timeout = Duration.ofMillis(Math.round(1000 * values.number("timeout")));
    try {
      start();
    } catch (IOException e) {
      throw failure(e);
    }
    try {
      List<String> names = robot.sensors().stream().map(Channel::name).toList();
      inputs = inputs(values.text("inputs"), names);
      weights = weights("reward", values.text("reward"), names, 0);
      penalties = weights("penalty", values.text("penalty"), names, 0);
      limits = weights("limits", values.text("limits"), names, Double.POSITIVE_INFINITY);
      tolerances = weights("tolerance", values.text("tolerance"), names, 0);
      walk = values.text("forward").isBlank() ? null : walk(values, names);
    } catch (IllegalArgumentException e) {
      close();
      throw e;
    }
    spec = new Spec(Arrays.stream(inputs).mapToObj(robot.sensors()::get).toList(), robot.actuators());
    actuators = robot.actuators().size();
    stepsPerSecond = frequency(configuration);
  }

  static Path file(Values values, String name) {
    String text = values.text(name);
    Path file = Path.of(text).toAbsolutePath();
    if (text.isBlank() || !Files.isRegularFile(file)) {
      throw new IllegalArgumentException("%s: no file \"%s\"".formatted(name, text));
    }
    return file;
  }

  private static Walking.Settings walk(Values values, List<String> names) {
    double[] sideways = weights("sideways", values.text("sideways"), names, 0);
    int across = -1;
    for (int i = 0; i < sideways.length; i++) {
      if (sideways[i] != 0) {
        if (across >= 0) {
          throw new IllegalArgumentException("sideways: only one sensor is possible");
        }
        across = i;
      }
    }
    String forward = values.text("forward").strip();
    boolean backwards = forward.startsWith("-");
    return new Walking.Settings(
        index("forward", backwards ? forward.substring(1) : forward, names), backwards, across, across < 0 ? 0 : sideways[across],
        numbers("feet", values.text("feet"), names), numbers("joints", values.text("joints"), names),
        values.on("alternate"), values.text("height").isBlank() ? -1 : index("height", values.text("height"), names),
        values.on("rhythm"), numbers("tilts", values.text("tilts"), names),
        values.number("cruise"), values.whole("bounce"), values.number("stride"), values.number("naturalness"), values.whole("patience"));
  }

  private static int[] numbers(String setting, String text, List<String> names) {
    return text.isBlank()
        ? new int[0]
        : Arrays.stream(text.split(",")).mapToInt(name -> index(setting, name, names)).toArray();
  }

  private static int[] inputs(String text, List<String> names) {
    if (text.isBlank()) {
      int[] all = new int[names.size()];
      Arrays.setAll(all, i -> i);
      return all;
    }
    return Arrays.stream(text.split(",")).mapToInt(name -> index("inputs", name, names)).toArray();
  }

  /** The numbers in a text like "sensor: number, sensor: number"; sensors that are not in it get the other one. */
  private static double[] weights(String setting, String text, List<String> names, double otherwise) {
    double[] weights = new double[names.size()];
    Arrays.fill(weights, otherwise);
    if (text.isBlank()) {
      return weights;
    }
    for (String part : text.split(",")) {
      int colon = part.lastIndexOf(':');
      try {
        weights[index(setting, part.substring(0, Math.max(colon, 0)), names)] =
            Double.parseDouble(part.substring(colon + 1));
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("%s: \"%s\" has no number".formatted(setting, part.strip()), e);
      }
    }
    return weights;
  }

  private static int index(String setting, String name, List<String> names) {
    int index = names.indexOf(name.strip());
    if (index < 0) {
      throw new IllegalArgumentException(
          "%s: the robot has no sensor \"%s\". Known: %s".formatted(setting, name.strip(), names));
    }
    return index;
  }

  @Override
  public Spec spec() {
    return spec;
  }

  private void start() throws IOException {
    process = new YarsProcess(executable, configuration, window);
    resets = 0;
    client = new YarsClient(process.nextPort(timeout), timeout);
    robot = client.robot();
  }

  /** Every trial begins with a reset, also the first, because YARS starts slightly differently without one. */
  @Override
  public double[] reset(long seed) {
    if (closed) {
      throw new IllegalStateException("Closed");
    }
    finished = true;
    if (process != null && resets < maxResets) {
      try {
        return begin();
      } catch (IOException e) {
        // YARS has ended since the last trial. Nothing is lost, so try again with a new one.
        kill();
      }
    }
    try {
      stop();
      start();
      return begin();
    } catch (IOException e) {
      throw failure(e);
    }
  }

  private double[] begin() throws IOException {
    client.reset(actuators);
    resets++;
    int port = process.nextPort(timeout);
    client.close();
    client = new YarsClient(port, timeout);
    double[] sensors = client.sensors();
    now = sensors;
    steps = 0;
    lastValues = null;
    lastChanges = new double[actuators];
    walking = walk == null ? null : new Walking(walk, sensors, stepsPerSecond);
    finished = false;
    return selected(sensors);
  }

  @Override
  public Step step(double[] motors) {
    if (finished) {
      throw new IllegalStateException("Finished; reset first");
    }
    double[] values = motors.clone();
    for (int i = 0; i < values.length; i++) {
      // Not a number would break the physics.
      values[i] = Double.isNaN(values[i]) ? 0 : values[i];
    }
    double[] sensors;
    try {
      sensors = client.step(values);
      if (sensors.length != weights.length) {
        throw new IOException("Expected %d sensor values, not %d".formatted(weights.length, sensors.length));
      }
    } catch (IOException e) {
      finished = true;
      throw failure(e);
    }
    steps++;
    now = sensors;
    double reward = -reversalPenalty * reversals(values);
    boolean beyond = false;
    for (int i = 0; i < weights.length; i++) {
      reward += weights[i] * sensors[i] - penalties[i] * Math.max(0, Math.abs(sensors[i]) - tolerances[i]);
      beyond |= Math.abs(sensors[i]) > limits[i];
    }
    boolean broken = !Arrays.stream(sensors).allMatch(Double::isFinite);
    boolean stuck = false;
    if (walking != null && !broken) {
      reward += walking.step(sensors);
      stuck = walking.stuck();
    }
    finished = broken || beyond || stuck || steps == maxSteps;
    return new Step(selected(sensors), broken ? 0 : reward, finished);
  }

  @Override
  public List<Channel> everything() {
    return robot.sensors();
  }

  @Override
  public double[] everyValue(double[] sensors) {
    return now;
  }

  @Override
  public double stepsPerSecond() {
    return stepsPerSecond;
  }

  /** YARS does not send it, so it has to come from the file, which can be JSON or XML. */
  static double frequency(Path file) {
    try {
      String text = COMMENT.matcher(Files.readString(file)).replaceAll("");
      for (Pattern form : FREQUENCY) {
        var found = form.matcher(text);
        if (found.find()) {
          return Double.parseDouble(found.group(1));
        }
      }
      return USUAL_FREQUENCY;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public List<Double> traits() {
    return walking == null ? List.of() : walking.traits();
  }

  /** How many motor commands turn round in this step. Very small changes do not count. */
  private int reversals(double[] values) {
    int reversals = 0;
    for (int i = 0; lastValues != null && i < values.length; i++) {
      double change = values[i] - lastValues[i];
      if (Math.abs(change) > SMALLEST_CHANGE) {
        if (change * lastChanges[i] < 0) {
          reversals++;
        }
        lastChanges[i] = change;
      }
    }
    lastValues = values;
    return reversals;
  }

  private double[] selected(double[] sensors) {
    double[] selected = new double[inputs.length];
    for (int i = 0; i < inputs.length; i++) {
      selected[i] = sensors[inputs[i]];
    }
    return selected;
  }

  private YarsException failure(IOException e) {
    String lines = process == null ? "" : process.lastLines();
    kill();
    String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    return new YarsException(
        "YARS failed: " + reason + (lines.isEmpty() ? "" : "\nIts last output:\n" + lines), e);
  }

  /** Without waiting: a YARS that has failed does not end by itself. */
  private void kill() {
    if (client != null) {
      client.close();
      client = null;
    }
    if (process != null) {
      process.kill();
      process = null;
    }
  }

  private void stop() {
    if (process == null) {
      return;
    }
    try {
      client.quit();
      process.close();
    } catch (IOException e) {
      // It has already ended.
    }
    kill();
  }

  /** The process number of YARS, 0 if none is running. */
  long pid() {
    return process == null ? 0 : process.pid();
  }

  @Override
  public void close() {
    closed = true;
    finished = true;
    stop();
  }
}
