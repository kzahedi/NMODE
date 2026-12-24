package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Sensors: forward, sideways, two feet, one joint. */
class WalkingTest {
  private static final int STEPS = 100;

  private static Walking.Settings settings(double stride, double naturalness, int patience) {
    return new Walking.Settings(0, false, 1, 0.5, new int[] {2, 3}, new int[] {4}, false, -1, false, new int[0], 0, 0, stride, naturalness, patience);
  }

  private interface Body {
    double[] at(int step);
  }

  private static double walk(Walking.Settings settings, Body body) {
    var walking = new Walking(settings, body.at(0), 50);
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
  void tellsGaitsApart() {
    var slow = new Walking(settings(0, 1, 0), steps(4, 0, 25).at(0), 50);
    var fast = new Walking(settings(0, 1, 0), steps(4, 0, 5).at(0), 50);
    for (int i = 1; i <= STEPS; i++) {
      slow.step(steps(4, 0, 25).at(i));
      fast.step(steps(4, 0, 5).at(i));
    }
    // Both feet together are always half on the ground; a step of one second is 1 per second and foot.
    assertEquals(0.5, slow.traits().get(0), 0.01);
    assertEquals(0.5, fast.traits().get(0), 0.01);
    assertEquals(1 / 1.5, slow.traits().get(1), 0.01);
    assertEquals(5 / 5.5, fast.traits().get(1), 0.01);
    assertEquals(Walking.TRAITS.size(), slow.traits().size());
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
    assertTrue(natural > 3 && natural < 4, "" + natural);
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
    var walking = new Walking(settings(0, 0, 20), new double[] {0, 0, 0, 0, 0}, 50);
    for (int i = 1; i <= 40; i++) {
      walking.step(new double[] {0.05 * i, 0, 0, 0, 0});
      assertFalse(walking.stuck());
    }
    for (int i = 0; i < 20; i++) {
      walking.step(new double[] {2, 0, 0, 0, 0});
    }
    assertTrue(walking.stuck());
  }

  /** Four feet at 2 to 5, body height at 1; no sideways, no joints. */
  private static double four(double cruise, Body body) {
    int[] feet = {2, 3, 4, 5};
    return walk(new Walking.Settings(0, false, -1, 0, feet, new int[0], true, 1, false, new int[0], cruise, 0, 0, 1, 0), body);
  }

  private static Body gait(double bobbing, int... shift) {
    return i -> {
      double[] v = {4.0 * i / STEPS, 1 + bobbing * (i % 2), 0, 0, 0, 0};
      for (int k = 0; k < 4; k++) {
        v[2 + k] = (i + shift[k]) / 10 % 2;
      }
      return v;
    };
  }

  @Test
  void alternatingNeighboursAndACalmBodyCountMore() {
    double trot = four(0, gait(0, 0, 10, 10, 0));
    double pairs = four(0, gait(0, 0, 0, 10, 10));
    double jump = four(0, gait(0, 0, 0, 0, 0));
    assertEquals(4, trot, 0.05);
    assertTrue(trot > pairs && pairs > jump, trot + " " + pairs + " " + jump);
    assertTrue(four(0, gait(0.02, 0, 10, 10, 0)) < trot - 0.5);
  }

  @Test
  void moreThanCruisingSpeedDoesNotCount() {
    Body trot = gait(0, 0, 10, 10, 0); // 4 m in 2 s
    assertEquals(four(0, trot), four(2, trot), 1e-9);
    assertEquals(four(0, trot) / 2, four(1, trot), 1e-9);
  }

  @Test
  void alternatingNeedsPairs() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new Walking.Settings(0, false, -1, 0, new int[] {1, 2, 3}, new int[0], true, -1, false, new int[0], 0, 0, 0, 1, 0));
  }

  @Test
  void bouncingFeetAreOneStepButCountLess() {
    int[] feet = {2, 3};
    var exact = new Walking.Settings(0, false, 1, 0, feet, new int[0], false, -1, false, new int[0], 0, 0, 0.8, 0, 0);
    var held = new Walking.Settings(0, false, 1, 0, feet, new int[0], false, -1, false, new int[0], 0, 2, 0.8, 0, 0);
    var natural = new Walking.Settings(0, false, 1, 0, feet, new int[0], false, -1, false, new int[0], 0, 2, 0.8, 1, 0);
    Body firm = steps(4, 0, 10);
    Body bouncing = i -> i % 10 == 4 ? change(change(firm.at(i), 2, 0), 3, 0) : firm.at(i);
    assertEquals(4, walk(held, bouncing), 0.01);
    assertTrue(walk(exact, bouncing) < 2.5);
    assertTrue(walk(natural, bouncing) < walk(natural, firm));
  }

  @Test
  void rockingBodyCountsLessButNotASteadyTilt() {
    var settings = new Walking.Settings(0, false, -1, 0, new int[0], new int[0], false, -1, false, new int[] {1}, 0, 0, 0, 1, 0);
    assertEquals(4, walk(settings, i -> new double[] {4.0 * i / STEPS, 7}), 1e-9);
    assertEquals(2, walk(settings, i -> new double[] {4.0 * i / STEPS, 7 + (i % 2 == 0 ? 8 : -8)}), 1e-6);
  }

  private static double evenness(java.util.function.IntToDoubleFunction height) {
    var rhythm = new Rhythm(50);
    for (int i = 0; i < 1000; i++) {
      rhythm.add(height.applyAsDouble(i));
    }
    return rhythm.evenness();
  }

  @Test
  void aSineHasTheBestRhythm() {
    var random = new java.util.Random(1);
    double sine = evenness(i -> 1 + 0.03 * Math.sin(i / 12.0));
    double uneven = evenness(i -> 1 + 0.03 * Math.sin(i / 12.0) + 0.03 * Math.sin(i / 19.7));
    double noise = evenness(i -> 1 + 0.03 * random.nextGaussian());
    assertTrue(sine > 0.98, "" + sine);
    assertTrue(uneven < 0.8, "" + uneven);
    assertTrue(noise < 0.2, "" + noise);
    assertTrue(evenness(i -> 1 + 0.0001 * i) < 0.05);
    assertEquals(0, evenness(i -> 1), 1e-9);
  }

  @Test
  void rhythmNeedsTheHeight() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new Walking.Settings(0, false, -1, 0, new int[0], new int[0], false, -1, true, new int[0], 0, 0, 0, 1, 0));
  }

  /** Many robots of YARS have only ten steps per second. */
  @Test
  void knowsHowLongAStepTakes() {
    var settings = new Walking.Settings(0, false, -1, 0, new int[0], new int[0], false, -1, false, new int[0], 0.5, 0, 0, 0, 0);
    var walking = new Walking(settings, new double[] {0}, 10);
    double way = 0;
    for (int i = 1; i <= 100; i++) {
      way += walking.step(new double[] {i});
    }
    assertEquals(0.5 * 10, way, 1e-9, "ten seconds at the greatest speed that counts");
  }

  @Test
  void canGoTheOtherWay() {
    var settings = new Walking.Settings(0, true, -1, 0, new int[0], new int[0], false, -1, false, new int[0], 0, 0, 0, 0, 0);
    assertEquals(3, new Walking(settings, new double[] {1}, 10).step(new double[] {-2}), 1e-12);
  }
}
