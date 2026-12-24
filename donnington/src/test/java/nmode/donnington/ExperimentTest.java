package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExperimentTest {
  @TempDir private Path folder;

  /** Two wheels on a line. The position has no limits, as in YARS. */
  private static final class Cart implements Environment {
    private static final List<Channel> ALL =
        List.of(
            new Channel("left wheel", -1, 1), new Channel("right wheel", -1, 1), new Channel("belly", 0, 1),
            new Channel("position 1", -1e5, 1e5));
    private final int last;
    private double[] now;
    private int steps;
    boolean closed;

    Cart(Values values) {
      last = values.whole("steps");
    }

    @Override
    public Spec spec() {
      return new Spec(ALL, List.of(new Channel("left", -1, 1), new Channel("right", -1, 1)));
    }

    @Override
    public double stepsPerSecond() {
      return 10;
    }

    @Override
    public double[] reset(long seed) {
      steps = 0;
      now = new double[4];
      return now;
    }

    @Override
    public Step step(double[] motors) {
      steps++;
      double x = now[3] + (motors[0] + motors[1]) / 20;
      now = new double[] {motors[0], motors[1], x > 1 ? 1 : 0, x};
      return new Step(now, 1000, steps == last);
    }

    @Override
    public void close() {
      closed = true;
    }
  }

  private Task task(String text) throws IOException {
    return task(text, Cart::new);
  }

  private Task task(String text, java.util.function.Function<Values, Environment> simulator) throws IOException {
    Files.writeString(folder.resolve("cart.json"), "{\"controller\": {\"frequency\": 10}}");
    String source = "class Test extends Experiment {\n" + text + "\n}\n";
    return new ExperimentTask("Test", source, Experiments.compile("Test", source), folder, simulator);
  }

  private static final String START = "{ robot(\"cart.json\"); seconds(2); parameters(\"speed\", 2, \"offset\", 0.5); }\n";
  private static final String SIMPLE =
      START
          + """
          Sensor left = sensor("left wheel"), way = sensor("position 1");
          double sum;
          protected void step(double[] p) { sum += p[0] * left.now(); }
          protected double score(double[] p) { return sum / steps() + p[1]; }
          """;

  private static double run(Environment environment, double left, double right) {
    environment.reset(1);
    double sum = 0;
    Step step;
    do {
      step = environment.step(new double[] {left, right});
      sum += step.reward();
    } while (!step.finished());
    return sum;
  }

  private static Values values(Task task, String... given) {
    var all = new HashMap<String, String>();
    for (int i = 0; i < given.length; i += 2) {
      all.put(given[i], given[i + 1]);
    }
    return new Values(task.parameters(), all);
  }

  @Test
  void givesTheParametersToStepAndScore() throws Exception {
    Task task = task(SIMPLE);
    try (var cart = task.create(values(task))) {
      assertEquals(2 * 0.25 + 0.5, run(cart, 0.25, 0), 1e-12);
      assertEquals(2 * 0.25 + 0.5, run(cart, 0.25, 0), 1e-12, "a new trial begins at 0");
    }
    try (var cart = task.create(values(task, "speed", "-4", "offset", "0"))) {
      assertEquals(-1, run(cart, 0.25, 0), 1e-12);
    }
    assertEquals(List.of("speed", "offset", "seconds"), task.parameters().stream().map(Parameter::name).limit(3).toList());
    assertEquals(List.of("executable", "configuration"), task.fixed());
    assertEquals(folder.resolve("cart.json").toString(), values(task).text("configuration"));
  }

  @Test
  void theNetworkSeesOnlyWhatHasLimits() throws Exception {
    Task task = task(SIMPLE);
    try (var cart = task.create(values(task))) {
      assertEquals(List.of("left wheel", "right wheel", "belly"), cart.spec().sensors().stream().map(Channel::name).toList());
      cart.reset(1);
      assertArrayEquals(new double[] {0.5, 1, 0}, cart.step(new double[] {0.5, 1}).sensors());
      assertEquals(4, cart.everything().size());
    }
    Task own = task(START + """
        Test() { inputs("right *"); input("way", 0, 2, () -> sensor.now() - 1); }
        Sensor sensor = sensor("position 1");
        protected void step(double[] p) {}
        protected double score(double[] p) { return 0; }
        """);
    try (var cart = own.create(values(own))) {
      assertEquals(List.of(new Channel("right wheel", -1, 1), new Channel("way", 0, 2)), cart.spec().sensors());
      cart.reset(1);
      assertArrayEquals(new double[] {1, -0.9}, cart.step(new double[] {1, 1}).sensors(), 1e-12);
    }
  }

  @Test
  void canEndEarlyAndKnowsTheTime() throws Exception {
    Task task = task(START + """
        Sensor belly = sensor("belly");
        protected void step(double[] p) { if (belly.on()) stop(); }
        protected double score(double[] p) { return time(); }
        """);
    try (var cart = task.create(values(task))) {
      assertEquals(2, run(cart, 0, 0), 1e-12);
      assertEquals(1.1, run(cart, 1, 1), 1e-12);
    }
  }

  @Test
  void startsAtRandomIfWanted() throws Exception {
    Task task = task(START + """
        { randomStart(1); }
        Sensor way = sensor("position 1");
        double start = way.now();
        protected void step(double[] p) {}
        protected double score(double[] p) { return start + 100 * steps(); }
        """);
    try (var cart = task.create(values(task))) {
      cart.reset(3);
      double one = cart.everyValue(null)[3];
      cart.reset(4);
      double other = cart.everyValue(null)[3];
      cart.reset(3);
      assertNotEquals(0, one);
      assertNotEquals(one, other);
      assertEquals(one, cart.everyValue(null)[3]);
      assertEquals(2000, run(cart, 0, 0), 1, "the trial itself has its full length");
    }
  }

  @Test
  void hasBuildingBlocks() throws Exception {
    Task task = task(START + """
        Meter far = meter("distance", "position *"), wheels = meter("average", "* wheel");
        protected void step(double[] p) {}
        protected double score(double[] p) { return far.value() + 10 * wheels.value(); }
        """);
    try (var cart = task.create(values(task))) {
      assertEquals(1 + 5, run(cart, 0.5, 0.5), 1e-9);
      assertEquals(1 + 5, run(cart, 0.5, 0.5), 1e-9);
    }
  }

  @Test
  void describesTheBehaviour() throws Exception {
    Task task = task(START + """
        Test() { measures("Wheels = average (* wheel) -1..1"); behaviour("Way", 0, 4, () -> way.now()); }
        Sensor way = sensor("position 1");
        protected void step(double[] p) {}
        protected double score(double[] p) { return 0; }
        """);
    assertEquals(List.of("Way", "Wheels"), task.traits(values(task)).stream().map(Trait::name).toList());
    try (var cart = task.create(values(task))) {
      run(cart, 0.5, 0.5);
      assertArrayEquals(new double[] {0.25, 0.75}, cart.traits().stream().mapToDouble(x -> x).toArray(), 1e-9);
    }
  }

  /** The same as the task "yars" with the same settings. */
  @Test
  void knowsHowToWalk() throws Exception {
    Task task = task("""
        Test() {
          robot("cart.json");
          seconds(4);
          double[] p = parameters("cruise", 0.5);
          walk = walk("position 1").cruise(p[0]).patience(1);
        }
        Walk walk;
        protected void step(double[] p) { if (walk.stuck()) stop(); }
        protected double score(double[] p) { return walk.value(); }
        """);
    try (var cart = task.create(values(task))) {
      assertEquals(0.5 * 4, run(cart, 1, 1), 1e-9);
      assertEquals(0, run(cart, 0, 0), 1e-9);
    }
    try (var cart = task.create(values(task, "cruise", "0.25"))) {
      assertEquals(1, run(cart, 1, 1), 1e-9);
    }
  }

  @Test
  void parametersCanBeExplained() throws Exception {
    Task task = task(SIMPLE.replace("parameters(\"speed\", 2, \"offset\", 0.5)", "parameters(\"speed\", 2, \"How fast\", \"offset\", 0.5, \"more\", 1, \"Unused\")"));
    assertEquals(
        List.of("How fast", "p[1] in Test.java", "Unused"), task.parameters().stream().limit(3).map(Parameter::description).toList());
    assertEquals("0.5", values(task).text("offset"));
  }

  @Test
  void findsShapesNextToTheRobot() throws Exception {
    Files.createDirectories(folder.resolve("meshes"));
    Files.writeString(folder.resolve("meshes/leg.ply"), "ply");
    Path plain = Files.writeString(folder.resolve("plain.json"), "{\"filename\": \"ply/of-yars.ply\"}");
    assertEquals(plain, RobotFile.complete(plain));
    Path robot = Files.writeString(folder.resolve("robot.json"), "{\"filename\" : \"meshes/leg.ply\", \"name\": \"meshes/leg.ply\"}");
    assertEquals(
        "{\"filename\" : \"" + folder.resolve("meshes/leg.ply") + "\", \"name\": \"meshes/leg.ply\"}",
        Files.readString(RobotFile.complete(robot)));
  }

  /** The commands alone decide in one case, the state alone in the other. */
  @Test
  void measuresMorphologicalComputation() {
    var random = new Random(1);
    assertEquals(0, morphology((w, a) -> a, random), 0.01);
    assertEquals(1, morphology((w, a) -> w > 0 ? -0.5 : 0.5, random), 0.01);
    assertEquals(0, morphology((w, a) -> 0.5, random), 1e-9, "what never changes says nothing");
  }

  private static double morphology(java.util.function.DoubleBinaryOperator next, Random random) {
    var setup = new Setup(List.of(new Channel("w", -1, 1)), List.of(new Channel("a", -1, 1)), 10);
    var meter = new Morphology(List.of(new Experiment.Sensor(setup, false, 0)), List.of(new Experiment.Sensor(setup, true, 0)), 2);
    setup.now = new double[] {0.5};
    for (int i = 0; i < 5000; i++) {
      double a = random.nextBoolean() ? 0.5 : -0.5;
      setup.commands = new double[] {a};
      setup.now = new double[] {next.applyAsDouble(setup.now[0], a)};
      meter.add();
    }
    return meter.value();
  }

  private String problem(String text) {
    return assertThrows(
            IllegalArgumentException.class,
            () -> {
              Task task = task(text);
              try (var cart = task.create(values(task))) {
                run(cart, 1, 1);
              }
            })
        .getMessage();
  }

  @Test
  void saysWhereAMistakeIs() {
    String rest = "\nprotected void step(double[] p) {}\nprotected double score(double[] p) { return 0; }";
    String typo = problem(START + "protected void step(double[] p) { summ += 1; }\nprotected double score(double[] p) { return 0; }");
    assertTrue(typo.startsWith("Test.java, line 3: cannot find symbol"), typo);
    String unknown = problem(START + "Sensor eye = sensor(\"eye\");" + rest);
    assertTrue(unknown.startsWith("Test.java, line 3: the robot has no sensor \"eye\". Known: left wheel"), unknown);
    String beyond = problem(START + "protected void step(double[] p) { double x = p[7]; }\nprotected double score(double[] p) { return 0; }");
    assertTrue(beyond.startsWith("Test.java, line 3: ") && beyond.contains("Index 7 out of bounds"), beyond);
    String late = problem(START + "protected void step(double[] p) { sensor(\"belly\"); }\nprotected double score(double[] p) { return 0; }");
    assertTrue(late.contains("sensors belongs into the constructor"), late);
    String early = problem("{ behaviour(\"way\", 0, 1, () -> way.now()); }\nSensor way = sensor(\"position 1\");" + rest);
    assertTrue(early.contains("illegal forward reference. Put the settings into a constructor"), early);
    String wide = problem(START + "{ inputs(\"position 1\"); }" + rest);
    assertTrue(wide.contains("has no limits"), wide);
    String taken = problem("{ robot(\"cart.json\"); parameters(\"seconds\", 1); }" + rest);
    assertTrue(taken.contains("is a setting of NMODE"), taken);
    String odd = problem("{ robot(\"cart.json\"); parameters(\"speed\"); }" + rest);
    assertTrue(odd.contains("parameters needs a name, then a number"), odd);
  }

  @Test
  void closesTheSimulatorAfterAMistake() throws Exception {
    var carts = new java.util.ArrayList<Cart>();
    Task task = task(START + "Sensor eye = sensor(\"eye\");\nprotected void step(double[] p) {}\nprotected double score(double[] p) { return 0; }",
        v -> {
          carts.add(new Cart(v));
          return carts.getLast();
        });
    assertThrows(IllegalArgumentException.class, () -> task.create(values(task)));
    assertTrue(carts.getFirst().closed);
  }

  @Test
  void findsFilesAndReadsThemAgainAfterAChange() throws Exception {
    Path home = Files.createDirectories(folder.resolve("cart"));
    Path file = home.resolve("Cart.java");
    Files.writeString(file, "class Cart extends Experiment {" + SIMPLE + "}");
    var experiments = new Experiments(folder);
    assertEquals(List.of(file), experiments.files());
    Task first = experiments.named("Cart");
    assertSame(first, experiments.named("Cart"));
    assertEquals("pole", experiments.named("pole").name());
    assertEquals(home.resolve("cart.json").toString(), values(first).text("configuration"));
    Files.writeString(file, "class Cart extends Experiment {" + SIMPLE.replace("\"speed\", 2", "\"speed\", 3") + "}");
    assertEquals("3.0", values(experiments.named("Cart")).text("speed"));
    var e = assertThrows(IllegalArgumentException.class, () -> experiments.named("Card"));
    assertTrue(e.getMessage().contains("[Cart]"), e.getMessage());
  }

  /** Someone else's run must not start a program just because it is in a list. */
  @Test
  void doesNotRunWhatWasNeverAllowed() {
    String source = "// " + System.nanoTime() + "\nclass Other extends Experiment { static { System.setProperty(\"other.ran\", \"yes\"); }\n" + SIMPLE + "}\n";
    var e = assertThrows(IllegalArgumentException.class, () -> Experiments.saved("Other", source));
    assertTrue(e.getMessage().contains("nmode allow"), e.getMessage());
    assertEquals(null, System.getProperty("other.ran"));
    Experiments.allow(source);
    assertEquals("Other", Experiments.saved("Other", source).name());
    assertEquals("yes", System.getProperty("other.ran"));
  }

  @Test
  void writesAFileToBeginWith() throws Exception {
    String text = Experiments.starter("Cart", folder.resolve("cart.json"), Cart.ALL, List.of(new Channel("left", -1, 1)), 10);
    var task = new ExperimentTask("Cart", text, Experiments.compile("Cart", text), folder, Cart::new);
    Files.writeString(folder.resolve("cart.json"), "{\"controller\": {\"frequency\": 10}}");
    try (var cart = task.create(values(task, "seconds", "1"))) {
      assertEquals(0.5, run(cart, 0.5, 0), 1e-12);
    }
    assertEquals(Map.of("neuronCost", "0.0", "synapseCost", "0.001"), task.evolution());
  }
}
