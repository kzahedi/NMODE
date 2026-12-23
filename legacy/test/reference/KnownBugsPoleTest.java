package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import Evolution.Pole.Pole;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Bugs 6 and 7 of doc/refactoring/PLAN.md: the force cost and the friction of the old pole simulator. */
class KnownBugsPoleTest {
  private static final double GRAVITY = 9.81;
  private static final double CART = 1.0;
  private static final double POLE = 0.1;
  /** Half the length of the pole. */
  private static final double LENGTH = 0.5;
  private static final double CART_FRICTION = 0.0005;
  private static final double POLE_FRICTION = 0.000002;

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  /** The simulator calls its panels once per step, so a panel can listen to every force. */
  @Test
  void bug6_forceCostIsThatOfTheLastStepOnly() {
    var forces = new ArrayList<Double>();
    double free = fitness(0, new ArrayList<>());
    double charged = fitness(1, forces);
    assertEquals(1000, forces.size());
    double mean = forces.stream().mapToDouble(Math::abs).average().orElseThrow();
    double last = Math.abs(forces.getLast());
    // The cost factor is 1, so the difference should be the mean force.
    assertEquals(last, free - charged, 1e-9);
    assertTrue(mean > 3 * last, "mean force " + mean + ", last force " + last);
  }

  private static double fitness(double costOfForce, List<Double> forces) {
    var pole = Old.pole(3);
    pole.setCostForce(costOfForce);
    pole.setPhasePanel(e -> forces.add(pole.getForceCar()));
    var net = PolePhysics.controller(new double[] {0.5, 4, 1, 1}, 0, 0);
    Old.set(net, "random", new Random(4));
    pole.evaluate(net);
    assertEquals(1000, pole.getSimTime());
    return pole.getOutputPerf();
  }

  /**
   * Puts the accelerations of the old code into Newton's equations and looks at what is left over: that is the
   * friction the old code really applies. It should be a force of -0.0005 sgn(speed) on the cart and a torque of
   * -0.000002 * angular speed on the pole (Barto, Sutton and Anderson 1983; Florian 2007, equations 14 and 15).
   */
  @Test
  void bug7_frictionIsTooWeakOnTheCartAndPushesThePole() {
    var random = new Random(7);
    var pole = Old.pole(7);
    int gainsEnergy = 0;
    int states = 10_000;
    for (int i = 0; i < states; i++) {
      double angle = 0.5 * random.nextDouble() - 0.25;
      double speed = random.nextGaussian();
      double angleSpeed = random.nextGaussian();
      double force = 20 * random.nextDouble() - 10;
      PolePhysics.setState(pole, 0, angle, speed, angleSpeed, force);
      pole.updatePoleSystem();
      double acceleration = Old.getDouble(pole, "rate_rate_loc_cart");
      double angleAcceleration = Old.getDouble(pole, "rate_rate_ang_pole");
      double sin = Math.sin(angle);
      double cos = Math.cos(angle);
      double cartFriction =
          (CART + POLE) * acceleration
              + POLE * LENGTH * (angleAcceleration * cos - angleSpeed * angleSpeed * sin)
              - force;
      double poleFriction =
          4.0 / 3.0 * POLE * LENGTH * LENGTH * angleAcceleration
              + POLE * LENGTH * acceleration * cos
              - POLE * GRAVITY * LENGTH * sin;
      // Correct would be -CART_FRICTION * sgn(speed): the old code applies a twentieth of it.
      assertEquals(-POLE * LENGTH * CART_FRICTION * Math.signum(speed), cartFriction, 1e-13);
      // Correct would be -POLE_FRICTION * angleSpeed: the old code has the other sign and adds cart friction.
      double applied =
          POLE * LENGTH * cos / (CART + POLE)
              * (POLE_FRICTION * angleSpeed + (1 - POLE * LENGTH) * CART_FRICTION * Math.signum(speed));
      assertEquals(applied, poleFriction, 1e-13);
      if (cartFriction * speed + poleFriction * angleSpeed > 0) {
        gainsEnergy++;
      }
    }
    // Friction must never add energy. Here it does in more than a fifth of the states.
    assertTrue(gainsEnergy > states / 5, gainsEnergy + " of " + states);
  }

  /** Both simulators run the same good controllers from the same starts, with the old coefficients. */
  @Test
  void bug7_effectOnFitnessIsSmall() {
    var random = new Random(8);
    int runs = 200;
    double[] difference = new double[runs];
    for (int i = 0; i < runs; i++) {
      double[] weights = {
        0.5 + 0.2 * random.nextGaussian(),
        4 + 0.2 * random.nextGaussian(),
        1 + 0.2 * random.nextGaussian(),
        1 + 0.2 * random.nextGaussian()
      };
      Pole old = run(new FrictionPole(true), weights, i);
      Pole corrected = run(new FrictionPole(false), weights, i);
      // The copy runs the old equations unchanged, so the friction is the only difference.
      assertEquals(run(new Pole(), weights, i).getOutputPerf(), old.getOutputPerf());
      assertEquals(old.getSimTime() == 1000, corrected.getSimTime() == 1000);
      difference[i] = Math.abs(old.getOutputPerf() - corrected.getOutputPerf());
    }
    Arrays.sort(difference);
    // Out of a fitness of up to 100.
    assertEquals(0.026, difference[runs / 2], 0.005);
    assertTrue(difference[runs - 1] < 1, "largest " + difference[runs - 1]);
  }

  private static Pole run(Pole pole, double[] weights, long seed) {
    ActionListener nobody = e -> {};
    pole.setPhasePanel(nobody);
    pole.setFirstReturnPanel(nobody);
    FrictionPole.set(pole, "rand", new Random(seed));
    var net = PolePhysics.controller(weights, 0, 0);
    Old.set(net, "random", new Random(seed));
    pole.evaluate(net);
    return pole;
  }

  /** The old simulator with either its own friction or the one from the literature. */
  static final class FrictionPole extends Pole {
    private final boolean old;

    FrictionPole(boolean old) {
      this.old = old;
    }

    static void set(Pole pole, String field, Object value) {
      try {
        var f = Pole.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(pole, value);
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(field, e);
      }
    }

    @Override
    public boolean updatePoleSystem() {
      if (old) {
        return super.updatePoleSystem();
      }
      double x = getLocCar();
      double angle = getAngPole();
      double speed = getRateLocCar();
      double angleSpeed = getRateAngPole();
      double cos = Math.cos(angle);
      double sin = Math.sin(angle);
      double mass = CART + POLE;
      double friction = CART_FRICTION * Math.signum(speed);
      double push = getForceCar() + POLE * LENGTH * angleSpeed * angleSpeed * sin;
      double angleAcceleration =
          (GRAVITY * sin - cos * (push - friction) / mass - POLE_FRICTION * angleSpeed / (POLE * LENGTH))
              / (LENGTH * (4.0 / 3.0 - POLE * cos * cos / mass));
      double acceleration = (push - POLE * LENGTH * angleAcceleration * cos - friction) / mass;
      angleSpeed += getTimeStep() * angleAcceleration;
      speed += getTimeStep() * acceleration;
      angle += getTimeStep() * angleSpeed;
      x += getTimeStep() * speed;
      boolean failed = Math.abs(x) > getMaxLocCar() || Math.abs(angle) > getMaxAngPole();
      set(this, "rate_ang_pole", angleSpeed);
      set(this, "rate_loc_cart", speed);
      set(this, "ang_pole", Math.clamp(angle, -getMaxAngPole(), getMaxAngPole()));
      set(this, "loc_cart", Math.clamp(x, -getMaxLocCar(), getMaxLocCar()));
      return failed;
    }
  }
}
