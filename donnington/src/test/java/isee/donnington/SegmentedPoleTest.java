package isee.donnington;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SegmentedPoleTest {
  private static final double DT = SegmentedPole.DT;

  static SegmentedPole pole(int segments, String... settings) {
    var given = new HashMap<String, String>();
    given.put("segments", "" + segments);
    for (int i = 0; i < settings.length; i += 2) {
      given.put(settings[i], settings[i + 1]);
    }
    return new SegmentedPole(new Values(SegmentedPole.PARAMETERS, given));
  }

  static SegmentedPole frictionless(int segments) {
    return pole(segments, "cartFriction", "0", "hingeFriction", "0");
  }

  /** x, angles, x speed, angle speeds. */
  static double[] state(SegmentedPole pole) {
    int n = pole.segments();
    var state = new double[2 * n + 2];
    state[0] = pole.x();
    state[n + 1] = pole.xSpeed();
    for (int i = 0; i < n; i++) {
      state[1 + i] = pole.angle(i);
      state[n + 2 + i] = pole.angleSpeed(i);
    }
    return state;
  }

  private static double[] randomState(int segments, Random random, double angle, double speed) {
    var state = new double[2 * segments + 2];
    for (int i = 0; i < state.length; i++) {
      state[i] = (i <= segments ? angle : speed) * (2 * random.nextDouble() - 1);
    }
    return state;
  }

  /**
   * The pole falls from nearly upright and swings through for 10 s. The drift is the error of the 0.01 s steps; the
   * height of the pole alone is worth about 1 J.
   */
  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3})
  void energyStaysTheSame(int segments) {
    var pole = frictionless(segments);
    var random = new Random(segments);
    double worst = 0;
    for (int run = 0; run < 20; run++) {
      pole.set(randomState(segments, random, 0.2, 0.2));
      double before = pole.energy();
      for (int i = 0; i < 1000; i++) {
        pole.move(0);
        worst = Math.max(worst, Math.abs(pole.energy() - before));
      }
    }
    double allowed = segments == 1 ? 1e-6 : 0.01;
    assertTrue(worst < allowed, "drift " + worst + " J");
  }

  /** The energy that the test above watches, computed directly from the centres of the segments. */
  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3, 5})
  void energyIsThatOfTheParts(int segments) {
    var pole = pole(segments);
    double[] s = randomState(segments, new Random(segments), 3, 4);
    pole.set(s);
    double m = 0.1 / segments;
    double l = 1.0 / segments;
    double v = s[segments + 1];
    double expected = v * v / 2;
    double endX = v;
    double endY = 0;
    double height = 0;
    for (int i = 0; i < segments; i++) {
      double angle = s[1 + i];
      double w = s[segments + 2 + i];
      double vx = endX + l / 2 * Math.cos(angle) * w;
      double vy = endY - l / 2 * Math.sin(angle) * w;
      expected += m * (vx * vx + vy * vy) / 2 + m * l * l / 12 * w * w / 2;
      expected += m * 9.81 * (height + l / 2 * Math.cos(angle));
      endX += l * Math.cos(angle) * w;
      endY -= l * Math.sin(angle) * w;
      height += l * Math.cos(angle);
    }
    assertEquals(expected, pole.energy(), 1e-12);
  }

  /** The usual equations, for example Barto, Sutton and Anderson 1983, without friction. */
  @Test
  void oneSegmentIsTheTextbookCartPole() {
    var pole = frictionless(1);
    var random = new Random(1);
    for (int run = 0; run < 100; run++) {
      double[] s = randomState(1, random, 3, 3);
      double force = 20 * random.nextDouble() - 10;
      double sin = Math.sin(s[1]);
      double cos = Math.cos(s[1]);
      double push = (force + 0.1 * 0.5 * s[3] * s[3] * sin) / 1.1;
      double angleAcceleration = (9.81 * sin - cos * push) / (0.5 * (4.0 / 3 - 0.1 * cos * cos / 1.1));
      double acceleration = push - 0.1 * 0.5 * angleAcceleration * cos / 1.1;
      assertArrayEquals(new double[] {acceleration, angleAcceleration}, pole.accelerations(s, force), 1e-12);
    }
  }

  /** Newton's laws for separate bodies with forces in the hinges, with friction and force. */
  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3, 5})
  void accelerationsAreThoseOfFreeBodies(int segments) {
    var pole = pole(segments, "cartFriction", "0.3", "hingeFriction", "0.02");
    var random = new Random(segments);
    for (int run = 0; run < 100; run++) {
      double[] s = randomState(segments, random, 3, 5);
      double force = 20 * random.nextDouble() - 10;
      double[] expected = FreeBodies.accelerations(s, force, 0.3, 0.02);
      double[] actual = pole.accelerations(s, force);
      for (int i = 0; i < expected.length; i++) {
        assertEquals(expected[i], actual[i], 1e-9 * Math.max(1, Math.abs(expected[i])));
      }
    }
  }

  /** One second, in which the pole falls through the lowest point. */
  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3})
  void fallingPoleMovesLikeFreeBodies(int segments) {
    var pole = frictionless(segments);
    double[] start = new double[2 * segments + 2];
    for (int i = 1; i <= segments; i++) {
      start[i] = 0.5 + 0.1 * i;
    }
    pole.set(start);
    for (int i = 0; i < 100; i++) {
      pole.move(2);
    }
    assertArrayEquals(FreeBodies.move(start, 2, 1, 20_000), state(pole), 2e-4);
  }

  /** With the cart free to move, the hanging pole swings with w^2 = g / (l * (4/3 - m / (M + m))), l half the length. */
  @Test
  void hangingPoleHasTheRightFrequency() {
    var pole = frictionless(1);
    pole.set(0, Math.PI + 1e-3, 0, 0);
    double w = Math.sqrt(9.81 / (0.5 * (4.0 / 3 - 0.1 / 1.1)));
    for (int i = 1; i <= 1000; i++) {
      pole.move(0);
      assertEquals(1e-3 * Math.cos(w * i * DT), pole.angle(0) - Math.PI, 1e-8);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3})
  void leftAndRightAreTheSame(int segments) {
    var pole = pole(segments);
    var mirrored = pole(segments);
    double[] start = randomState(segments, new Random(segments), 0.1, 0.5);
    pole.set(start);
    for (int i = 0; i < start.length; i++) {
      start[i] = -start[i];
    }
    mirrored.set(start);
    for (int i = 0; i < 300; i++) {
      pole.move(3 * Math.sin(i));
      mirrored.move(-3 * Math.sin(i));
    }
    double[] other = state(mirrored);
    double[] one = state(pole);
    for (int i = 0; i < one.length; i++) {
      assertEquals(one[i], -other[i]);
    }
  }

  @Test
  void frictionTakesEnergyAway() {
    for (String friction : new String[] {"cartFriction", "hingeFriction"}) {
      var pole = pole(2, "cartFriction", "0", "hingeFriction", "0", friction, "0.1");
      pole.set(0, 2, 2.5, 0, 0, 0);
      double before = pole.energy();
      for (int i = 0; i < 500; i++) {
        pole.move(0);
      }
      assertTrue(pole.energy() < before - 0.001, friction);
    }
  }

  @Test
  void seedDecidesOnTheStart() {
    var pole = pole(3);
    double[] first = pole.reset(5);
    assertEquals(8, first.length);
    pole.step(new double[] {10});
    pole.reset(6);
    pole.step(new double[] {-10});
    assertArrayEquals(first, pole.reset(5));
    assertArrayEquals(first, pole(3).reset(5));
    assertFalse(Arrays.equals(first, pole.reset(6)));
    for (int seed = 0; seed < 200; seed++) {
      double[] start = pole.reset(seed);
      assertTrue(Math.abs(start[0]) <= 0.5);
      for (int i = 1; i <= 3; i++) {
        assertTrue(Math.abs(start[i]) <= Math.toRadians(1));
      }
      for (int i = 4; i < 8; i++) {
        assertEquals(0, start[i]);
      }
    }
  }

  @Test
  void aTrialLeavesNothingBehind() {
    var used = pole(2);
    used.reset(1);
    for (int i = 0; i < 15; i++) {
      used.step(new double[] {7});
    }
    var fresh = pole(2);
    used.reset(9);
    fresh.reset(9);
    for (int i = 0; i < 30; i++) {
      Step a = used.step(new double[] {0.1});
      Step b = fresh.step(new double[] {0.1});
      assertArrayEquals(a.sensors(), b.sensors());
      assertEquals(a.reward(), b.reward());
    }
    assertEquals(fresh.steps(), used.steps());
  }

  @Test
  void sensorsAreTheState() {
    var pole = pole(2);
    pole.set(0.1, 0.2, 0.3, 0.4, 0.5, 0.6);
    Step step = pole.step(new double[] {1});
    assertArrayEquals(state(pole), step.sensors());
    var blind = pole(2, "speeds", "false");
    assertEquals(3, blind.reset(1).length);
    assertEquals(3, blind.step(new double[] {1}).sensors().length);
    assertEquals("[x, angle 1, angle 2]", blind.spec().sensors().stream().map(Channel::name).toList().toString());
    assertEquals(
        "[x, angle, x speed, angle speed]", pole(1).spec().sensors().stream().map(Channel::name).toList().toString());
  }

  @Test
  void leavingTheTrackOrFallingEndsTheTrial() {
    var pole = pole(1);
    pole.set(2.399, 0, 1, 0);
    assertTrue(pole.step(new double[] {0}).finished());
    assertTrue(pole.failed());
    assertThrows(IllegalStateException.class, () -> pole.step(new double[] {0}));

    double limit = Math.toRadians(15);
    pole.set(0, limit - 0.001, 0, 1);
    assertTrue(pole.step(new double[] {0}).finished());
    assertTrue(pole.failed());
    pole.set(0, -limit + 0.001, 0, 0);
    assertFalse(pole.step(new double[] {0}).finished());

    var several = pole(3);
    several.set(0, 0, 0, Math.toRadians(35), 0, 0, 0, 0);
    assertFalse(several.step(new double[] {0}).finished());
    several.set(0, 0, 0, Math.toRadians(35.9), 0, 0, 0, 1);
    assertTrue(several.step(new double[] {0}).finished());
  }

  @Test
  void balancingEarns100PointsIn1000Steps() {
    var pole = pole(2, "steps", "1000");
    pole.set(new double[6]);
    double total = 0;
    int steps = 0;
    for (boolean finished = false; !finished; steps++) {
      Step step = pole.step(new double[1]);
      total += step.reward();
      finished = step.finished();
    }
    assertEquals(1000, steps);
    assertFalse(pole.failed());
    assertEquals(100, total, 1e-9);
  }

  /** Bug 6: every step costs, not only the last one. */
  @Test
  void forceCostsInEveryStep() {
    var cheap = pole(1);
    var costly = pole(1, "forceCost", "2");
    cheap.set(new double[4]);
    costly.set(new double[4]);
    for (int i = 0; i < 10; i++) {
      double force = i % 2 == 0 ? 5 : -5;
      double difference = cheap.step(new double[] {force}).reward() - costly.step(new double[] {force}).reward();
      assertEquals(2 * 0.01 * 0.5, difference, 1e-15);
    }
  }

  @Test
  void motorHasLimits() {
    var pole = pole(1);
    pole.reset(1);
    pole.step(new double[] {1000});
    assertEquals(10, pole.force());
    pole.step(new double[] {Double.NEGATIVE_INFINITY});
    assertEquals(-10, pole.force());
    assertTrue(Double.isFinite(pole.step(new double[] {Double.NaN}).reward()));
    assertEquals(0, pole.force());
  }

  @Test
  void startBeyondTheLimitIsRefused() {
    var e = assertThrows(IllegalArgumentException.class, () -> pole(1, "startAngle", "20"));
    assertTrue(e.getMessage().contains("startAngle"), e.getMessage());
    pole(1, "startAngle", "20", "angleLimit", "30");
  }

  /**
   * A calculated controller keeps the pole up for 20 s from every start: the task can be solved. Three segments leaning
   * by 1 degree, in different directions, are too much for 10 N in 6% of the starts, so they start with less.
   */
  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3})
  void canBeBalanced(int segments) {
    double[] gains = Balancer.gains(segments);
    var pole = pole(segments, "steps", "2000", "startAngle", segments == 3 ? "0.5" : "2");
    for (int seed = 0; seed < 200; seed++) {
      double[] sensors = pole.reset(seed);
      boolean finished = false;
      while (!finished) {
        double force = 0;
        for (int i = 0; i < gains.length; i++) {
          force -= gains[i] * sensors[i];
        }
        Step step = pole.step(new double[] {force});
        sensors = step.sensors();
        finished = step.finished();
      }
      assertFalse(pole.failed(), "failed after %d steps, seed %d".formatted(pole.steps(), seed));
      assertEquals(2000, pole.steps());
      assertTrue(Math.abs(pole.angle(segments - 1)) < 0.01, "not at rest: " + pole.angle(segments - 1));
    }
  }
}
