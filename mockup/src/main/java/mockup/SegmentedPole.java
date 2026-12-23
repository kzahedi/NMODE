package mockup;

import java.util.random.RandomGenerator;

/** A cart with a pole of 1 to 3 segments, 1 m long in all. Simplified: the mass of a segment sits at its end. */
final class SegmentedPole {
  static final double DT = 0.01;
  static final double TRACK = 2.4;
  private static final double CART = 1;
  private static final double MASS = 0.1;
  private static final double GRAVITY = 9.81;
  private static final double FRICTION = 0.002;

  final int segments;
  final double maxForce;
  final double maxAngle;
  double x;
  double speed;
  final double[] angle;
  final double[] rotation;
  double force;
  double time;
  private final double[][] a;
  private final double[] b;

  SegmentedPole(int segments) {
    this.segments = segments;
    maxForce = new double[] {10, 20, 40}[segments - 1];
    maxAngle = segments == 1 ? Math.PI / 12 : Math.PI / 5;
    angle = new double[segments];
    rotation = new double[segments];
    a = new double[segments + 1][segments + 1];
    b = new double[segments + 1];
  }

  void start(RandomGenerator random, double amount) {
    x = amount * 1.6 * (random.nextDouble() - 0.5);
    double lean = amount * 0.3 * (random.nextDouble() - 0.5);
    for (int i = 0; i < segments; i++) {
      angle[i] = lean;
      rotation[i] = 0;
    }
    speed = 0;
    force = 0;
    time = 0;
  }

  double[] sensors() {
    double[] s = new double[2 * segments + 2];
    double unit = Math.PI / 12;
    s[0] = x / TRACK;
    s[segments + 1] = speed / TRACK;
    for (int i = 0; i < segments; i++) {
      s[1 + i] = angle[i] / unit;
      s[segments + 2 + i] = rotation[i] / unit;
    }
    return s;
  }

  boolean failed() {
    boolean failed = Math.abs(x) > TRACK;
    for (double each : angle) {
      failed |= Math.abs(each) > maxAngle;
    }
    return failed;
  }

  void step(double motor) {
    force = maxForce * motor;
    int parts = segments == 1 ? 1 : 5;
    for (int i = 0; i < parts; i++) {
      move(DT / parts);
    }
    time += DT;
  }

  private void move(double dt) {
    double l = 1.0 / segments;
    a[0][0] = CART + segments * MASS;
    b[0] = force;
    for (int i = 0; i < segments; i++) {
      double above = MASS * (segments - i);
      double sin = Math.sin(angle[i]);
      a[0][i + 1] = a[i + 1][0] = above * l * Math.cos(angle[i]);
      b[0] += above * l * sin * rotation[i] * rotation[i];
      b[i + 1] = above * GRAVITY * l * sin - FRICTION * rotation[i];
      for (int j = 0; j < segments; j++) {
        double both = MASS * (segments - Math.max(i, j)) * l * l;
        a[i + 1][j + 1] = both * Math.cos(angle[i] - angle[j]);
        b[i + 1] -= both * Math.sin(angle[i] - angle[j]) * rotation[j] * rotation[j];
      }
    }
    solve();
    speed += dt * b[0];
    x += dt * speed;
    for (int i = 0; i < segments; i++) {
      rotation[i] += dt * b[i + 1];
      angle[i] += dt * rotation[i];
    }
  }

  /** Elimination without pivoting: the mass matrix is positive definite. */
  private void solve() {
    int n = b.length;
    for (int i = 0; i < n; i++) {
      for (int r = i + 1; r < n; r++) {
        double f = a[r][i] / a[i][i];
        for (int c = i; c < n; c++) {
          a[r][c] -= f * a[i][c];
        }
        b[r] -= f * b[i];
      }
    }
    for (int i = n - 1; i >= 0; i--) {
      for (int c = i + 1; c < n; c++) {
        b[i] -= a[i][c] * b[c];
      }
      b[i] /= a[i][i];
    }
  }
}
