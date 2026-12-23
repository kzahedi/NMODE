package isee.donnington;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Sensors: forward, sideways, two feet, one joint. */
class WalkingTest {
  private static final int STEPS = 100;

  private static Walking.Settings settings(double stride, double naturalness, int patience) {
    return new Walking.Settings(0, 1, 0.5, new int[] {2, 3}, new int[] {4}, stride, naturalness, patience);
  }

  private interface Body {
    double[] at(int step);
  }

  private static double walk(Walking.Settings settings, Body body) {
    var walking = new Walking(settings, body.at(0));
    double sum = 0;
    for (int i = 1; i <= STEPS; i++) {
      sum += walking.step(body.at(i));
    }
    return sum;
  }

  /** Feet take turns every {@code half} steps; the joint swings evenly. */
  private static Body steps(double metres, double aside, int half) {
    return i ->
        new double[] {
          7 + metres * i / STEPS, 3 + aside * i / STEPS, i / half % 2, 1 - i / half % 2, Math.sin(0.05 * i)
        };
  }

  @Test
  void onlyTheWayAlongTheTrackCounts() {
    assertEquals(4, walk(settings(0, 0, 0), steps(4, 0, 10)), 1e-9);
    assertEquals(3, walk(settings(0, 0, 0), steps(4, -2, 10)), 1e-9);
    assertEquals(-5, walk(settings(0, 1, 0), steps(-4, 2, 10)), 1e-9);
  }

  @Test
  void shortStepsCountLess() {
    // Each foot comes down 5 times in 4 m, so a step has 0.8 m.
    assertEquals(4, walk(settings(0.8, 0, 0), steps(4, 0, 10)), 1e-9);
    assertEquals(2, walk(settings(1.6, 0, 0), steps(4, 0, 10)), 1e-9);
    assertTrue(walk(settings(0.8, 0, 0), steps(4, 0, 2)) < 1);
  }

  @Test
  void naturalWalkCountsMore() {
    double natural = walk(settings(0, 1, 0), steps(4, 0, 10));
    assertTrue(natural > 3.5 && natural < 4, "" + natural);
    Body good = steps(4, 0, 10);
    Body lazyFoot = i -> change(good.at(i), 2, 0);
    Body draggedFoot = i -> change(good.at(i), 2, 1);
    Body trembling = i -> change(good.at(i), 4, i % 2);
    for (Body worse : new Body[] {lazyFoot, draggedFoot, trembling}) {
      assertTrue(walk(settings(0, 1, 0), worse) < natural - 0.5);
      assertEquals(4, walk(settings(0, 0, 0), worse), 1e-9);
    }
  }

  private static double[] change(double[] sensors, int which, double value) {
    sensors[which] = value;
    return sensors;
  }

  @Test
  void standingInANaturalWayEarnsNothing() {
    assertEquals(0, walk(settings(0.2, 1, 0), steps(0, 0, 10)), 1e-9);
  }

  @Test
  void stuckWithoutProgress() {
    var walking = new Walking(settings(0, 0, 20), new double[] {0, 0, 0, 0, 0});
    for (int i = 1; i <= 40; i++) {
      walking.step(new double[] {0.05 * i, 0, 0, 0, 0});
      assertFalse(walking.stuck());
    }
    for (int i = 0; i < 20; i++) {
      walking.step(new double[] {2, 0, 0, 0, 0});
    }
    assertTrue(walking.stuck());
  }
}
