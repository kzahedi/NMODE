package isee.windsor;

import isee.donnington.Channel;
import isee.donnington.Environment;
import isee.donnington.Spec;
import isee.donnington.Step;

/** A simulator in which a person can push along: the push is added to the first motor, up to what that can do. */
final class Pushed implements Environment {
  final Environment inside;
  /** In the units of the motor. */
  double push;

  Pushed(Environment inside) {
    this.inside = inside;
  }

  @Override
  public Spec spec() {
    return inside.spec();
  }

  @Override
  public double[] reset(long seed) {
    return inside.reset(seed);
  }

  @Override
  public Step step(double[] motors) {
    if (push == 0) {
      return inside.step(motors);
    }
    Channel motor = inside.spec().motors().getFirst();
    double[] together = motors.clone();
    together[0] = Math.clamp(motors[0] + push, motor.min(), motor.max());
    return inside.step(together);
  }

  @Override
  public void close() {
    inside.close();
  }
}
