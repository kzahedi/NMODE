package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Against {@link FakeYars}, and against the real one if the environment variables name it. */
@Timeout(60)
class YarsTest {
  @TempDir private Path folder;

  /** A configuration for the fake, and a script that starts it. */
  private Yars yars(String configuration, String... settings) throws IOException {
    Path script = folder.resolve("yars");
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    Files.writeString(
        script,
        "#!/bin/sh\nexec '%s' -Djava.net.preferIPv4Stack=true -XX:TieredStopAtLevel=1 -cp '%s' %s \"$@\"\n"
            .formatted(java, System.getProperty("java.class.path"), FakeYars.class.getName()));
    assertTrue(script.toFile().setExecutable(true));
    Path file = Files.createTempFile(folder, "robot", ".xml");
    Files.writeString(file, configuration);
    return new Yars(values(script, file, settings));
  }

  private static Values values(Path executable, Path file, String... settings) {
    var given = new HashMap<String, String>();
    given.put("executable", executable.toString());
    given.put("configuration", file.toString());
    for (int i = 0; i < settings.length; i += 2) {
      given.put(settings[i], settings[i + 1]);
    }
    return new Values(Yars.PARAMETERS, given);
  }

  private static boolean ended(long pid) throws InterruptedException {
    var process = ProcessHandle.of(pid);
    for (int i = 0; i < 200 && process.isPresent() && process.get().isAlive(); i++) {
      Thread.sleep(10);
    }
    return process.isEmpty() || !process.get().isAlive();
  }

  @Test
  void readsTheRobot() throws Exception {
    try (var yars = yars("")) {
      assertEquals(
          List.of(
              new Channel("front", -1, 1),
              new Channel("left wheel", -1, 1),
              new Channel("body position 1", -100000, 100000),
              new Channel("body position 2", -100000, 100000),
              new Channel("muscle Force", 0, 5)),
          yars.spec().sensors());
      assertEquals(List.of(new Channel("drive 1", -1, 1), new Channel("drive 2", -2, 2)), yars.spec().motors());
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 10})
  void everyTrialIsTheSame(int ratio) throws Exception {
    try (var yars = yars("ratio=" + ratio, "steps", "30", "reward", "left wheel: 0.5, body position 1 : -1")) {
      double[] firstStart = null;
      double[] firstEnd = null;
      for (int trial = 0; trial < 5; trial++) {
        double[] sensors = yars.reset(trial);
        double[] start = sensors;
        assertEquals(5, sensors.length);
        Step step = null;
        for (int i = 0; i < 30; i++) {
          step = yars.step(new double[] {0.5, -1});
          assertEquals(sensors[2] + 0.001 * ratio * 0.5, step.sensors()[2], 1e-9);
          assertEquals(0.25 - step.sensors()[2], step.reward(), 1e-12);
          assertEquals(i == 29, step.finished());
          sensors = step.sensors();
        }
        assertThrows(IllegalStateException.class, () -> yars.step(new double[2]));
        // Something else in between, which must leave nothing behind.
        yars.reset(trial);
        yars.step(new double[] {0.1 * trial, 1});
        if (trial == 0) {
          firstStart = start;
          firstEnd = step.sensors();
        }
        assertArrayEquals(firstStart, start);
        assertArrayEquals(firstEnd, step.sensors());
      }
    }
  }

  @Test
  void penaltiesDoNotDependOnTheSign() throws Exception {
    try (var yars = yars("", "reward", "left wheel: 1", "penalty", "left wheel: 0.5")) {
      yars.reset(1);
      for (double speed : new double[] {0.8, -0.8}) {
        double wheel = speed;
        double reward = 0;
        for (int i = 0; i < 3; i++) {
          Step step = yars.step(new double[] {speed, 0});
          wheel = step.sensors()[1];
          reward = step.reward();
        }
        assertEquals(wheel - 0.5 * Math.abs(wheel), reward, 1e-12);
        assertEquals(Math.signum(speed), Math.signum(wheel));
      }
    }
  }

  @Test
  void turningRoundCosts() throws Exception {
    try (var yars = yars("", "reversalPenalty", "3")) {
      yars.reset(1);
      // Up, up, down, a little up (too little), down, still, up; the second motor always goes up.
      double[] first = {0, 0.2, 0.4, 0.1, 0.105, -0.2, -0.2, 0.3};
      double[] costs = {0, 0, 0, 3, 0, 0, 0, 3};
      for (int i = 0; i < first.length; i++) {
        assertEquals(-costs[i], yars.step(new double[] {first[i], 0.1 * i}).reward(), 1e-12, "step " + i);
      }
      yars.reset(1);
      assertEquals(0, yars.step(new double[] {1, 1}).reward(), 1e-12);
      assertEquals(0, yars.step(new double[] {0, 0}).reward(), 1e-12);
    }
  }

  @Test
  void limitEndsTheTrial() throws Exception {
    for (double speed : new double[] {1, -1}) {
      try (var yars = yars("ratio=10", "limits", "body position 1: 0.045", "steps", "100")) {
        double before = yars.reset(1)[2];
        int steps = 0;
        Step step;
        do {
          step = yars.step(new double[] {speed, 0});
          steps++;
        } while (!step.finished());
        assertTrue(Math.abs(step.sensors()[2]) > 0.045 && steps < 100, before + " after " + steps + ": " + step);
      }
    }
  }

  @Test
  void networkGetsOnlyTheChosenSensors() throws Exception {
    try (var yars = yars("", "inputs", "left wheel, front")) {
      assertEquals(List.of("left wheel", "front"), yars.spec().sensors().stream().map(Channel::name).toList());
      yars.reset(1);
      assertArrayEquals(new double[] {0.25, 0.49}, yars.step(new double[] {0.25, Double.NaN}).sensors(), 0.02);
    }
  }

  @Test
  void severalRunAtTheSameTime() throws Exception {
    try (var threads = Executors.newFixedThreadPool(4)) {
      var results = new ArrayList<Future<double[]>>();
      for (int n = 0; n < 4; n++) {
        double motor = 0.2 * n;
        results.add(
            threads.submit(
                () -> {
                  try (var yars = yars("ratio=10", "steps", "50")) {
                    yars.reset(1);
                    Step step = yars.step(new double[] {motor, 0});
                    while (!step.finished()) {
                      step = yars.step(new double[] {motor, 0});
                    }
                    return step.sensors();
                  }
                }));
      }
      for (int n = 0; n < 4; n++) {
        assertEquals(2.25 + 50 * 0.01 * 0.2 * n, results.get(n).get(50, TimeUnit.SECONDS)[2], 1e-9);
      }
    }
  }

  @Test
  void newProcessBeforeThePortsRunOut() throws Exception {
    try (var yars = yars("ratio=1")) {
      long first = yars.pid();
      for (int i = 0; i < 100; i++) {
        yars.reset(i);
        assertEquals(first, yars.pid());
      }
      yars.reset(100);
      assertNotEquals(first, yars.pid());
      assertTrue(ended(first));
    }
  }

  @Test
  void crashIsReportedAndTheNextTrialWorks() throws Exception {
    try (var yars = yars("crashAt=12")) {
      yars.reset(1);
      long first = yars.pid();
      var e =
          assertThrows(
              YarsException.class,
              () -> {
                for (int i = 0; i < 100; i++) {
                  yars.step(new double[2]);
                }
              });
      assertTrue(e.getMessage().contains("the hinge is broken"), e.getMessage());
      assertTrue(ended(first));
      assertThrows(IllegalStateException.class, () -> yars.step(new double[2]));
      yars.reset(2);
      assertEquals(5, yars.step(new double[2]).sensors().length);
    }
  }

  @Test
  void crashBetweenTwoTrialsIsNotNoticed() throws Exception {
    try (var yars = yars("")) {
      double[] start = yars.reset(1);
      long first = yars.pid();
      ProcessHandle.of(first).orElseThrow().destroyForcibly();
      assertTrue(ended(first));
      assertArrayEquals(start, yars.reset(1));
    }
  }

  @Test
  void missingAnswerIsReported() throws Exception {
    try (var yars = yars("hangAt=5", "timeout", "3")) {
      yars.reset(1);
      long first = yars.pid();
      long before = System.nanoTime();
      var e =
          assertThrows(
              YarsException.class,
              () -> {
                while (true) {
                  yars.step(new double[2]);
                }
              });
      double seconds = (System.nanoTime() - before) / 1e9;
      assertTrue(seconds > 2.5 && seconds < 10, "after " + seconds + " s: " + e.getMessage());
      assertTrue(ended(first));
    }
  }

  @Test
  void brokenPhysicsEndsTheTrial() throws Exception {
    try (var yars = yars("breakAt=4", "reward", "left wheel: 1")) {
      yars.reset(1);
      Step step = yars.step(new double[2]);
      while (!step.finished()) {
        step = yars.step(new double[2]);
      }
      assertEquals(0, step.reward());
      assertTrue(Double.isNaN(step.sensors()[1]));
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"ratio=10", "ratio=1", "stubborn=yes"})
  void closeEndsTheProcess(String configuration) throws Exception {
    var yars = yars(configuration);
    long pid = yars.pid();
    yars.reset(1);
    yars.close();
    assertTrue(ended(pid));
    yars.close();
    assertThrows(IllegalStateException.class, () -> yars.reset(1));
  }

  @Test
  void mistakesAreExplained() throws Exception {
    var failed = assertThrows(YarsException.class, () -> yars("startFails=yes"));
    assertTrue(failed.getMessage().contains("Cannot read this file"), failed.getMessage());
    var sensor = assertThrows(IllegalArgumentException.class, () -> yars("", "inputs", "front, back"));
    assertTrue(sensor.getMessage().contains("\"back\"") && sensor.getMessage().contains("left wheel"));
    for (String reward : List.of("front", "front: much", "back: 1", ": 1")) {
      var e = assertThrows(IllegalArgumentException.class, () -> yars("", "reward", reward));
      assertTrue(e.getMessage().startsWith("reward"), e.getMessage());
      assertThrows(IllegalArgumentException.class, () -> yars("", "penalty", reward));
      assertThrows(IllegalArgumentException.class, () -> yars("", "limits", reward));
    }
    Path missing = folder.resolve("missing");
    var file = assertThrows(IllegalArgumentException.class, () -> new Yars(values(missing, missing)));
    assertTrue(file.getMessage().contains("executable"), file.getMessage());
  }

  /** YARS is the program, YARS_VEHICLE its file xml/braitenberg_controller_tcpip.json. */
  @Test
  @EnabledIfEnvironmentVariable(named = "YARS", matches = ".+")
  @EnabledIfEnvironmentVariable(named = "YARS_VEHICLE", matches = ".+")
  void realYarsDrivesTheVehicle() throws Exception {
    Values values =
        values(
            Path.of(System.getenv("YARS")),
            Path.of(System.getenv("YARS_VEHICLE")),
            "steps",
            "200",
            "inputs",
            "left 1, left 2, left 3, right 3, right 2, right 1",
            "reward",
            "left wheel hinge sensor: 0.5, right wheel hinge sensor: 0.5");
    double[] end = null;
    long pid;
    try (var yars = new Yars(values)) {
      assertEquals(6, yars.spec().sensors().size());
      assertEquals(2, yars.spec().motors().size());
      for (int trial = 0; trial < 75; trial++) {
        yars.reset(trial);
        double fitness = 0;
        Step step;
        do {
          step = yars.step(new double[] {0.8, 0.6});
          fitness += step.reward();
        } while (!step.finished());
        // Something else in between, which must leave nothing behind.
        yars.reset(trial);
        yars.step(new double[] {-0.01 * trial, 1});
        assertTrue(fitness > 100, "fitness " + fitness);
        end = end == null ? step.sensors() : end;
        assertArrayEquals(end, step.sensors());
      }
      pid = yars.pid();
    }
    assertTrue(ended(pid));
  }

  @Test
  void sensorsThatTheNetworkDoesNotGetCanBeMeasured() throws Exception {
    // The rate is that of the controller, not of the physics.
    String configuration =
        "ratio=10\n#<simulator frequency=\"200\"> <!-- <controller frequency=\"7\"> --> <controller module=\"TCPIP\" frequency=\"20\">\n";
    try (var yars = yars(configuration, "steps", "40", "inputs", "front", "reward", "left wheel: 0.5")) {
      assertEquals(20, yars.stepsPerSecond());
      var all = new HashMap<String, String>();
      all.put("measures", "Speed = speed (body position 1) 0..1; Way = change (body position 1)");
      var measured = Measured.around(yars, new Values(Measured.PARAMETERS, all));
      assertEquals(1, measured.reset(1).length);
      for (int i = 0; i < 40; i++) {
        measured.step(new double[] {0.5, 0});
      }
      assertEquals(0.1, measured.traits().get(0), 1e-3);
      assertEquals(0.2, measured.traits().get(1), 1e-2);
    }
  }

  @Test
  void startsAnewAfterSoManyTrials() throws Exception {
    try (var yars = yars("ratio=10", "steps", "2", "restartAfter", "3")) {
      var used = new java.util.LinkedHashSet<Long>();
      for (int i = 0; i < 7; i++) {
        yars.reset(i);
        used.add(yars.pid());
      }
      assertEquals(3, used.size());
    }
  }

  /** With measures of its own, a run shows only those: one value for each axis. */
  @Test
  void measuresReplaceTheAxesForWalking() throws Exception {
    try (var yars = yars("", "steps", "3", "forward", "body position 1")) {
      var all = new HashMap<String, String>();
      all.put("measures", "Way = change (body position 1) 0..1");
      var measured = Measured.around(yars, new Values(Measured.PARAMETERS, all));
      measured.reset(1);
      while (!measured.step(new double[] {1, 1}).finished()) {}
      assertEquals(2, yars.traits().size());
      assertEquals(1, measured.traits().size());
    }
  }
}
