package nmode.donnington;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.Stream;

/** An {@link Experiment} as a task. */
final class ExperimentTask implements Task {
  private static final String GROUP = "Experiment";
  /** Those of YARS that have to do with the simulator and not with a score. */
  private static final List<String> OF_YARS = List.of("executable", "configuration", "restartAfter", "window", "timeout");
  /** Scores of experiments are often small, so the usual costs would count more than the behaviour. */
  private static final Map<String, String> EVOLUTION = Map.of("neuronCost", "0.0", "synapseCost", "0.001");

  private final String name;
  private final String source;
  private final Constructor<? extends Experiment> constructor;
  private final Setup described;
  private final List<Parameter> parameters = new ArrayList<>();
  private final Function<Values, Environment> simulator;

  /**
   * @param folder where the robot is if its file has no full path, or null
   * @param simulator gets the settings of the task "yars"
   */
  ExperimentTask(
      String name, String source, Class<? extends Experiment> type, Path folder, Function<Values, Environment> simulator) {
    this.name = name;
    this.source = source;
    this.simulator = simulator;
    try {
      constructor = type.getDeclaredConstructor();
    } catch (NoSuchMethodException e) {
      throw new IllegalArgumentException(name + ".java: the class must not have a constructor with parameters", e);
    }
    constructor.setAccessible(true);
    described = new Setup();
    make(described);
    described.begin();
    var names = new HashSet<String>();
    int number = 0;
    for (var each : described.parameters.entrySet()) {
      if (!each.getKey().matches("[A-Za-z][A-Za-z0-9 _-]*")) {
        throw new IllegalArgumentException(
            "%s.java: a parameter cannot be called \"%s\", only letters and numbers are possible".formatted(name, each.getKey()));
      }
      String text = each.getValue().text().isEmpty() ? "p[%d] in %s.java".formatted(number, name) : each.getValue().text();
      add(names, Parameter.number(each.getKey(), text, -1e12, 1e12, each.getValue().value()).in(GROUP));
      number++;
    }
    add(names, Parameter.number("seconds", "How long a trial lasts", 0.001, 1e6, described.seconds));
    for (Parameter p : Yars.PARAMETERS) {
      if (OF_YARS.contains(p.name())) {
        String standard =
            switch (p.name()) {
              case "executable" -> Home.yars();
              case "configuration" -> described.robot.isEmpty() || folder == null
                  ? described.robot
                  : folder.resolve(described.robot).toAbsolutePath().normalize().toString();
              default -> p.standard();
            };
        add(names, new Parameter(p.name(), p.description(), p.kind(), p.min(), p.max(), standard, p.group()));
      }
    }
    for (Parameter p : Measured.PARAMETERS) {
      add(names, p.name().equals("measures")
              ? new Parameter(p.name(), p.description(), p.kind(), p.min(), p.max(), described.measures, p.group())
              : p);
    }
    // Shows at once what is wrong with a standard value.
    new Values(parameters, Map.of());
  }

  private void add(HashSet<String> names, Parameter p) {
    if (!names.add(p.name())) {
      throw new IllegalArgumentException("%s.java: \"%s\" is a setting of NMODE. Choose another name".formatted(name, p.name()));
    }
    parameters.add(p);
  }

  private Experiment make(Setup setup) {
    try {
      return ScopedValue.where(Experiment.SETUP, setup).call(constructor::newInstance);
    } catch (InvocationTargetException e) {
      throw wrong(e.getCause());
    } catch (ReflectiveOperationException e) {
      throw new IllegalArgumentException(name + ".java: the class cannot be used: " + e.getMessage(), e);
    }
  }

  /** With the place in the file where it happened. */
  private IllegalArgumentException wrong(Throwable e) {
    if (e instanceof VirtualMachineError error && !(e instanceof StackOverflowError)) {
      throw error;
    }
    String file = name + ".java";
    String line =
        Arrays.stream(e.getStackTrace())
            .filter(s -> file.equals(s.getFileName()))
            .findFirst()
            .map(s -> ", line " + s.getLineNumber())
            .orElse("");
    boolean plain = e.getMessage() != null && (e instanceof IllegalArgumentException || e instanceof IllegalStateException);
    return new IllegalArgumentException(file + line + ": " + (plain ? e.getMessage() : e.toString()), e);
  }

  @Override
  public String name() {
    return name;
  }

  @Override
  public String description() {
    return "The experiment in " + name + ".java";
  }

  @Override
  public List<Parameter> parameters() {
    return List.copyOf(parameters);
  }

  @Override
  public List<String> fixed() {
    return List.of("executable", "configuration");
  }

  @Override
  public List<Trait> traits(Values values) {
    return Stream.concat(
            described.behaviours.stream().map(Setup.Behaviour::trait),
            Measure.parse(values.text("measures")).stream().map(Measure::trait))
        .toList();
  }

  @Override
  public String source() {
    return source;
  }

  @Override
  public Map<String, String> evolution() {
    var all = new HashMap<>(EVOLUTION);
    all.putAll(described.evolution);
    return all;
  }

  @Override
  public List<String> modules() {
    return List.copyOf(described.modules);
  }

  @Override
  public Environment create(Values values) {
    var forYars = new HashMap<String, String>();
    OF_YARS.forEach(p -> forYars.put(p, values.text(p)));
    double stepsPerSecond = Yars.frequency(Yars.file(values, "configuration"));
    int before = steps(described.randomStart, stepsPerSecond);
    int steps = Math.max(1, steps(values.number("seconds"), stepsPerSecond));
    forYars.put("steps", Integer.toString(before + steps));
    Environment robot = simulator.apply(new Values(Yars.PARAMETERS, forYars));
    Environment environment;
    try {
      environment = new Trying(robot, before, described.parameters.keySet().stream().mapToDouble(values::number).toArray());
    } catch (RuntimeException e) {
      robot.close();
      throw e;
    }
    Home.rememberYars(values.text("executable"));
    return Measured.around(environment, values, true);
  }

  private static int steps(double seconds, double stepsPerSecond) {
    return (int) Math.min(1_000_000, Math.round(seconds * stepsPerSecond));
  }

  /** The robot, with the score of the experiment. */
  private final class Trying implements Environment {
    private final Environment robot;
    private final int before;
    private final double[] values;
    private final Spec spec;
    private Setup setup;
    private Experiment experiment;
    private double[] now;
    private boolean finished = true;

    Trying(Environment robot, int before, double[] values) {
      this.robot = robot;
      this.before = before;
      this.values = values;
      // Shows at once whether all sensors exist.
      begin(new double[robot.everything().size()]);
      spec = new Spec(setup.inputs.stream().map(Setup.Input::channel).toList(), robot.spec().motors());
    }

    private void begin(double[] sensors) {
      setup = new Setup(robot.everything(), robot.spec().motors(), robot.stepsPerSecond());
      now = sensors;
      setup.now = sensors;
      setup.given = values.clone();
      experiment = make(setup);
      try {
        setup.begin();
        setup.start();
      } catch (IllegalArgumentException e) {
        throw wrong(e);
      }
    }

    @Override
    public Spec spec() {
      return spec;
    }

    @Override
    public List<Channel> everything() {
      return robot.everything();
    }

    @Override
    public double[] everyValue(double[] sensors) {
      return now;
    }

    @Override
    public double stepsPerSecond() {
      return robot.stepsPerSecond();
    }

    @Override
    public Environment inner() {
      return robot.inner();
    }

    @Override
    public double[] reset(long seed) {
      double[] sensors = robot.reset(seed);
      var random = new Random(seed);
      List<Channel> motors = spec.motors();
      for (int i = 0; i < before; i++) {
        sensors = robot.step(motors.stream().mapToDouble(m -> m.fromUnit(2 * random.nextDouble() - 1)).toArray()).sensors();
      }
      begin(robot.everyValue(sensors).clone());
      finished = false;
      return seen();
    }

    private double[] seen() {
      try {
        return setup.seen();
      } catch (RuntimeException e) {
        throw wrong(e);
      }
    }

    @Override
    public Step step(double[] motors) {
      if (finished) {
        throw new IllegalStateException("Finished; reset first");
      }
      Step step = robot.step(motors);
      double[] all = robot.everyValue(step.sensors()).clone();
      now = all;
      finished = step.finished();
      // YARS sends such values if the physics has broken down. Then only what was before counts.
      if (Arrays.stream(all).allMatch(Double::isFinite)) {
        setup.now = all;
        setup.commands = motors.clone();
        setup.steps++;
        try {
          setup.meters.forEach(Experiment.Meter::add);
          experiment.step(values.clone());
        } catch (RuntimeException | StackOverflowError e) {
          throw wrong(e);
        }
        finished |= setup.stopped;
      }
      return new Step(seen(), finished ? score() : 0, finished);
    }

    @Override
    public List<Double> traits() {
      try {
        return setup.behaviours.stream().map(b -> b.trait().share(b.value().getAsDouble())).toList();
      } catch (RuntimeException e) {
        throw wrong(e);
      }
    }

    private double score() {
      try {
        return experiment.score(values.clone());
      } catch (RuntimeException | StackOverflowError e) {
        throw wrong(e);
      }
    }

    @Override
    public void close() {
      robot.close();
    }
  }
}
