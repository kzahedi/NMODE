package nmode.donnington;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * A cart balances a pole made of one or more rigid, uniform segments joined by free hinges. The motor pushes the cart.
 *
 * <p>The whole pole is always 1 m long and weighs 0.1 kg, so more segments mean shorter ones: the reach of the pole and
 * the load of the motor stay the same, and only the number of hinges makes the task harder.
 *
 * <p>All angles are measured from upright, not from the segment below. The equations of motion come from the
 * Lagrangian. In every step the accelerations of the cart and of all segments are the solution of
 *
 * <pre>
 *   first[k] * cos(k) * xAcc + sum over j (both[k][j] * cos(k - j) * angleAcc[j])
 *       = first[k] * g * sin(k) - sum over j (both[k][j] * sin(k - j) * angleSpeed[j]^2) + friction
 *   (all masses) * xAcc + sum over k (first[k] * cos(k) * angleAcc[k])
 *       = force + sum over k (first[k] * sin(k) * angleSpeed[k]^2) + friction
 * </pre>
 *
 * where {@code first[k]} is mass times distance and {@code both[k][j]} mass times distance squared of everything that
 * segment k (and j) moves.
 */
public final class SegmentedPole implements Environment {
  public static final double GRAVITY = 9.81;
  public static final double CART_MASS = 1;
  public static final double POLE_MASS = 0.1;
  public static final double POLE_LENGTH = 1;
  /** The cart fails beyond this distance from the middle, in m. */
  public static final double TRACK = 2.4;
  /** The strongest push of the motor, in N. */
  public static final double MAX_FORCE = 10;
  /** Length of a step in s. */
  public static final double DT = 0.01;

  private static final double ANGLE_REWARD = 6;
  private static final double POSITION_REWARD = 4;

  static final List<Parameter> PARAMETERS =
      List.of(
          Parameter.whole("segments", "Number of segments of the pole, joined by free hinges", 1, 10, 1),
          Parameter.onOff("speeds", "The network also gets the speeds; without them it needs a memory", true),
          Parameter.whole("steps", "Longest duration in steps of 0.01 s", 1, 1_000_000, 1000),
          Parameter.number("startPosition", "The cart starts up to this far from the middle, in m", 0, TRACK, 0.5),
          Parameter.number(
              "startAngle",
              "Each segment starts leaning up to this far, in degrees; the motor is too weak for three beyond 0.5",
              0,
              90,
              1),
          Parameter.number(
              "angleLimit",
              "A segment that leans further has failed, in degrees; 0 means 15 for one segment, 36 for several",
              0,
              90,
              0),
          Parameter.number("cartFriction", "Friction of the cart in N per m/s", 0, 10, 0.0005),
          Parameter.number("hingeFriction", "Friction of each hinge in Nm per rad/s", 0, 1, 0.000002),
          Parameter.number("forceCost", "Points lost per second at full force; balancing earns up to 10", 0, 10, 0));

  private final Spec spec;
  private final int segments;
  private final boolean speeds;
  private final int maxSteps;
  private final double startPosition;
  private final double startAngle;
  private final double angleLimit;
  private final double cartFriction;
  private final double hingeFriction;
  private final double forceCost;
  private final double[] first;
  private final double[][] both;

  // x, angles, x speed, angle speeds: also the order of the sensors.
  private final double[] state;
  private double force;
  private int steps;
  private boolean failed;
  private boolean finished = true;

  // Working memory, so that a step does not have to allocate it.
  private final double[] probe;
  private final double[] slope;
  private final double[] sum;
  private final double[] sin;
  private final double[] cos;
  private final double[][] matrix;
  private final double[] right;

  public SegmentedPole(Values values) {
    segments = values.whole("segments");
    speeds = values.on("speeds");
    maxSteps = values.whole("steps");
    startPosition = values.number("startPosition");
    startAngle = Math.toRadians(values.number("startAngle"));
    double limit = values.number("angleLimit");
    if (limit == 0) {
      limit = segments == 1 ? 15 : 36;
    }
    angleLimit = Math.toRadians(limit);
    if (startAngle > angleLimit) {
      throw new IllegalArgumentException(
          "startAngle is %s degrees, beyond the limit of %s".formatted(values.text("startAngle"), limit));
    }
    cartFriction = values.number("cartFriction");
    hingeFriction = values.number("hingeFriction");
    forceCost = values.number("forceCost");
    spec = new Spec(sensorChannels(), List.of(new Channel("force", -MAX_FORCE, MAX_FORCE)));

    double mass = POLE_MASS / segments;
    double length = POLE_LENGTH / segments;
    first = new double[segments];
    both = new double[segments][segments];
    for (int k = 0; k < segments; k++) {
      // Segment k moves the segments above it by its whole length and its own centre by half of it.
      first[k] = mass * length * (segments - 1 - k + 0.5);
      for (int j = 0; j < segments; j++) {
        int upper = Math.max(k, j);
        both[k][j] = mass * length * length * (segments - 1 - upper + (k == j ? 1.0 / 3 : 0.5));
      }
    }

    int size = 2 * (segments + 1);
    state = new double[size];
    probe = new double[size];
    slope = new double[size];
    sum = new double[size];
    sin = new double[segments];
    cos = new double[segments];
    matrix = new double[segments + 1][segments + 1];
    right = new double[segments + 1];
  }

  /** The speeds have no natural limit; they get the range of the position per second, as in the old demo. */
  private List<Channel> sensorChannels() {
    var channels = new ArrayList<Channel>();
    for (String kind : speeds ? List.of("", " speed") : List.of("")) {
      channels.add(new Channel("x" + kind, -TRACK, TRACK));
      for (int i = 1; i <= segments; i++) {
        String number = segments == 1 ? "" : " " + i;
        channels.add(new Channel("angle" + kind + number, -angleLimit, angleLimit));
      }
    }
    return channels;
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
    var start = new double[state.length];
    start[0] = startPosition * (2 * random.nextDouble() - 1);
    for (int i = 1; i <= segments; i++) {
      start[i] = startAngle * (2 * random.nextDouble() - 1);
    }
    set(start);
    return sensors();
  }

  /** Starts from this state: x, angles, x speed, angle speeds. */
  void set(double... start) {
    System.arraycopy(start, 0, state, 0, state.length);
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
    // A network whose activations have grown beyond all numbers gets no force, so that the state stays usable.
    move(Double.isNaN(motors[0]) ? 0 : Math.clamp(motors[0], -MAX_FORCE, MAX_FORCE));
    steps++;

    failed = Math.abs(state[0]) > TRACK;
    double upright = 0;
    for (int i = 1; i <= segments; i++) {
      double lean = Math.abs(state[i]) / angleLimit;
      failed |= lean > 1;
      upright += Math.max(0, 1 - lean);
    }
    double middle = Math.max(0, 1 - Math.abs(state[0]) / TRACK);
    double reward =
        DT * (ANGLE_REWARD * upright / segments + POSITION_REWARD * middle - forceCost * Math.abs(force) / MAX_FORCE);
    finished = failed || steps == maxSteps;
    return new Step(sensors(), reward, finished);
  }

  private double[] sensors() {
    double[] sensors = new double[speeds ? state.length : segments + 1];
    System.arraycopy(state, 0, sensors, 0, sensors.length);
    return sensors;
  }

  /**
   * Only the motion: one step with this force, without limits and end. Shorter segments swing faster, so the step is
   * divided into as many parts as there are segments. Within the limits one part would do; this also keeps the energy
   * when the pole falls and swings through.
   */
  void move(double newForce) {
    force = newForce;
    for (int i = 0; i < segments; i++) {
      rungeKutta(DT / segments);
    }
  }

  private void rungeKutta(double dt) {
    slope(state);
    for (int i = 0; i < state.length; i++) {
      sum[i] = slope[i];
      probe[i] = state[i] + dt / 2 * slope[i];
    }
    slope(probe);
    for (int i = 0; i < state.length; i++) {
      sum[i] += 2 * slope[i];
      probe[i] = state[i] + dt / 2 * slope[i];
    }
    slope(probe);
    for (int i = 0; i < state.length; i++) {
      sum[i] += 2 * slope[i];
      probe[i] = state[i] + dt * slope[i];
    }
    slope(probe);
    for (int i = 0; i < state.length; i++) {
      state[i] += dt / 6 * (sum[i] + slope[i]);
    }
  }

  /** Accelerations of the cart and of the angles in this state. For tests. */
  double[] accelerations(double[] at, double withForce) {
    force = withForce;
    slope(at);
    return right.clone();
  }

  /** Writes how fast each value of the state changes to {@code slope}. */
  private void slope(double[] at) {
    int speed = segments + 1;
    matrix[0][0] = CART_MASS + POLE_MASS;
    right[0] = force - cartFriction * at[speed];
    for (int k = 0; k < segments; k++) {
      sin[k] = Math.sin(at[k + 1]);
      cos[k] = Math.cos(at[k + 1]);
      double w = at[speed + 1 + k];
      matrix[0][k + 1] = first[k] * cos[k];
      right[0] += first[k] * sin[k] * w * w;
      right[k + 1] = first[k] * GRAVITY * sin[k];
    }
    for (int k = 0; k < segments; k++) {
      double w = at[speed + 1 + k];
      // The hinge brakes the segment against the one below; the cart does not turn.
      double torque = hingeFriction * (k == 0 ? w : w - at[speed + k]);
      right[k + 1] -= torque;
      if (k > 0) {
        right[k] += torque;
      }
      matrix[k + 1][k + 1] = both[k][k];
      for (int j = k + 1; j < segments; j++) {
        double w2 = at[speed + 1 + j];
        double sinBetween = sin[k] * cos[j] - cos[k] * sin[j];
        matrix[k + 1][j + 1] = both[k][j] * (cos[k] * cos[j] + sin[k] * sin[j]);
        right[k + 1] -= both[k][j] * sinBetween * w2 * w2;
        right[j + 1] += both[k][j] * sinBetween * w * w;
      }
    }
    solve();
    for (int i = 0; i < speed; i++) {
      slope[i] = at[speed + i];
      slope[speed + i] = right[i];
    }
  }

  /**
   * Replaces {@code right} by the solution of matrix * solution = right. The matrix is symmetric, so only its upper
   * half is used, and positive definite, so elimination needs no search for pivots.
   */
  private void solve() {
    int n = right.length;
    for (int i = 0; i < n; i++) {
      double[] row = matrix[i];
      for (int r = i + 1; r < n; r++) {
        double factor = row[r] / row[i];
        for (int c = r; c < n; c++) {
          matrix[r][c] -= factor * row[c];
        }
        right[r] -= factor * right[i];
      }
    }
    for (int i = n - 1; i >= 0; i--) {
      for (int c = i + 1; c < n; c++) {
        right[i] -= matrix[i][c] * right[c];
      }
      right[i] /= matrix[i][i];
    }
  }

  public int segments() {
    return segments;
  }

  /** Length of one segment in m. */
  public double segmentLength() {
    return POLE_LENGTH / segments;
  }

  /** The lean at which a segment has failed, in rad. */
  public double angleLimit() {
    return angleLimit;
  }

  /** Position of the cart in m, 0 in the middle. */
  public double x() {
    return state[0];
  }

  /** Speed of the cart in m/s. */
  public double xSpeed() {
    return state[segments + 1];
  }

  /** Lean of a segment in rad, 0 upright, positive towards positive x. Segment 0 stands on the cart. */
  public double angle(int segment) {
    return state[1 + segment];
  }

  /** In rad/s. */
  public double angleSpeed(int segment) {
    return state[segments + 2 + segment];
  }

  /** The force of the last step in N. */
  public double force() {
    return force;
  }

  /** Steps since the start. */
  public int steps() {
    return steps;
  }

  /** Whether the cart or a segment went beyond its limit. */
  public boolean failed() {
    return failed;
  }

  /** Energy of motion and height in J, 0 for a pole at rest at the height of the cart. */
  public double energy() {
    double v = xSpeed();
    double energy = (CART_MASS + POLE_MASS) * v * v / 2;
    for (int k = 0; k < segments; k++) {
      double w = angleSpeed(k);
      energy += first[k] * (Math.cos(angle(k)) * (v * w + GRAVITY));
      for (int j = 0; j < segments; j++) {
        energy += both[k][j] * Math.cos(angle(k) - angle(j)) * w * angleSpeed(j) / 2;
      }
    }
    return energy;
  }
}
