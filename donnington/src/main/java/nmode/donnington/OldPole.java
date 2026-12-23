package nmode.donnington;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The pole demo of the original ISEE with its mistakes, only for comparing the new evolution with the old one. For
 * anything else use {@link SegmentedPole}.
 *
 * <p>The mistakes: friction acts with a wrong size on the cart and a wrong sign on the pole, and only the force of the
 * last step costs. The results are the same to the last digit, except that the cost is taken from the last reward and
 * not from the sum.
 */
public final class OldPole implements Environment {
  private static final double GRAVITY = 9.81;
  private static final double CART_MASS = 1;
  private static final double POLE_MASS = 0.1;
  private static final double HALF_LENGTH = 0.5;
  private static final double CART_FRICTION = 0.0005;
  private static final double POLE_FRICTION = 0.000002;
  private static final double MAX_FORCE = 10;
  private static final double DT = 0.01;
  private static final double TRACK = 2.4;
  private static final double ANGLE_LIMIT = Math.PI / 12;
  private static final double START_POSITION = 1.8;
  private static final double START_ANGLE = Math.PI / 15;
  private static final double ANGLE_REWARD = 6;
  private static final double POSITION_REWARD = 4;
  private static final double FORCE_COST = 0.0001;
  /** The motor is off in the first steps, so that the network can settle. */
  private static final int QUIET_STEPS = 3;

  static final List<Parameter> PARAMETERS =
      List.of(
          Parameter.onOff("speeds", "The network also gets the speeds; without them it needs a memory", true),
          Parameter.whole("steps", "Steps of 0.01 s that count for the fitness", 1, 1_000_000, 1000),
          Parameter.whole("warmUp", "Additional steps at the start that do not count", 0, 1_000_000, 0));

  private final Spec spec;
  private final boolean speeds;
  private final int warmUp;
  private final int maxSteps;

  private double x;
  private double angle;
  private double xSpeed;
  private double angleSpeed;
  private double force;
  private int steps;
  private boolean failed;
  private boolean finished = true;

  public OldPole(Values values) {
    speeds = values.on("speeds");
    warmUp = values.whole("warmUp");
    maxSteps = warmUp + values.whole("steps");
    var sensors = new ArrayList<Channel>();
    for (String kind : speeds ? List.of("", " speed") : List.of("")) {
      sensors.add(new Channel("x" + kind, -TRACK, TRACK));
      sensors.add(new Channel("angle" + kind, -ANGLE_LIMIT, ANGLE_LIMIT));
    }
    spec = new Spec(sensors, List.of(new Channel("force", -MAX_FORCE, MAX_FORCE)));
  }

  @Override
  public Spec spec() {
    return spec;
  }

  @Override
  public double stepsPerSecond() {
    return 1 / DT;
  }

  @Override
  public double[] reset(long seed) {
    var random = new SplittableRandom(seed);
    double startX = 2.0 * (random.nextDouble() - 0.5) * START_POSITION;
    double startAngle = 2.0 * (random.nextDouble() - 0.5) * START_ANGLE;
    return start(startX, startAngle);
  }

  double[] start(double startX, double startAngle) {
    set(startX, startAngle, 0, 0);
    return sensors();
  }

  void set(double newX, double newAngle, double newXSpeed, double newAngleSpeed) {
    x = newX;
    angle = newAngle;
    xSpeed = newXSpeed;
    angleSpeed = newAngleSpeed;
    force = 0;
    steps = 0;
    failed = false;
    finished = false;
  }

  @Override
  public Step step(double[] motors) {
    if (finished) {
      throw new IllegalStateException("Finished; reset first");
    }
    failed = move(steps < QUIET_STEPS ? 0 : motors[0]);
    double reward = 0;
    // The first step never counts, as in the old demo.
    if (steps > warmUp) {
      reward =
          ((1 - Math.abs(angle) / ANGLE_LIMIT) * ANGLE_REWARD + (1 - Math.abs(x) / TRACK) * POSITION_REWARD) * DT;
    }
    steps++;
    finished = failed || steps == maxSteps;
    if (finished) {
      reward -= FORCE_COST * (Math.abs(force) * DT) / DT;
    }
    return new Step(sensors(), reward, finished);
  }

  private double[] sensors() {
    return speeds ? new double[] {x, angle, xSpeed, angleSpeed} : new double[] {x, angle};
  }

  /** One step with this force. Returns whether it failed. The order of all calculations is that of the old demo. */
  boolean move(double newForce) {
    force = newForce;
    double cos = Math.cos(angle);
    double sin = Math.sin(angle);
    double sign = xSpeed > 0 ? 1 : xSpeed < 0 ? -1 : 0;

    double gravity = (POLE_MASS + CART_MASS) * GRAVITY * sin;
    double push =
        cos
            * (force
                - POLE_FRICTION * angleSpeed
                - CART_FRICTION * sign
                + POLE_MASS * HALF_LENGTH * angleSpeed * angleSpeed * sin);
    double angleAcceleration =
        (gravity - push) / (HALF_LENGTH * (4.0 / 3.0 * (POLE_MASS + CART_MASS) - POLE_MASS * cos * cos));
    double reaction = angleSpeed * angleSpeed * sin - angleAcceleration * cos - CART_FRICTION * sign;
    double xAcceleration = (force + POLE_MASS * HALF_LENGTH * reaction) / (CART_MASS + POLE_MASS);

    angleSpeed += DT * angleAcceleration;
    xSpeed += DT * xAcceleration;
    angle += DT * angleSpeed;
    x += DT * xSpeed;

    boolean beyond = Math.abs(x) > TRACK || Math.abs(angle) > ANGLE_LIMIT;
    if (beyond) {
      x = Math.clamp(x, -TRACK, TRACK);
      angle = Math.clamp(angle, -ANGLE_LIMIT, ANGLE_LIMIT);
    }
    return beyond;
  }

  /** Position of the cart in m, 0 in the middle. */
  public double x() {
    return x;
  }

  /** Lean of the pole in rad, 0 upright. */
  public double angle() {
    return angle;
  }

  /** In m/s. */
  public double xSpeed() {
    return xSpeed;
  }

  /** In rad/s. */
  public double angleSpeed() {
    return angleSpeed;
  }

  /** The force of the last step in N. */
  public double force() {
    return force;
  }

  /** Steps since the start. */
  public int steps() {
    return steps;
  }

  /** Whether the cart or the pole went beyond its limit. */
  public boolean failed() {
    return failed;
  }
}
