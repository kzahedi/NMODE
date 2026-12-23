package nmode.donnington;

/**
 * The same cart and pole, computed in another way: every body moves on its own by Newton's laws, and unknown forces in
 * the hinges hold them together. Shares nothing with {@link SegmentedPole} but the masses and lengths.
 */
final class FreeBodies {
  private FreeBodies() {}

  /** Accelerations of the cart and of the segment angles in this state: x, angles, x speed, angle speeds. */
  static double[] accelerations(double[] state, double force, double cartFriction, double hingeFriction) {
    int n = state.length / 2 - 1;
    double g = 9.81;
    double m = 0.1 / n;
    double half = 0.5 / n;
    double inertia = m * half * half / 3;
    // Unknowns: cart; for each segment the centre (x, y) and the angle; for each hinge the force (x, y) on the segment
    // above it.
    int size = 1 + 5 * n;
    var a = new double[size][size];
    var b = new double[size];
    a[0][0] = 1;
    a[0][hinge(n, 0)] = 1;
    b[0] = force - cartFriction * state[n + 1];
    for (int i = 0; i < n; i++) {
      double sin = Math.sin(state[1 + i]);
      double cos = Math.cos(state[1 + i]);
      double w = state[n + 2 + i];
      int body = 1 + 3 * i;
      int below = hinge(n, i);
      int above = hinge(n, i + 1);
      a[body][body] = m;
      a[body][below] = -1;
      a[body + 1][body + 1] = m;
      a[body + 1][below + 1] = -1;
      b[body + 1] = -m * g;
      a[body + 2][body + 2] = inertia;
      a[body + 2][below] = half * cos;
      a[body + 2][below + 1] = -half * sin;
      b[body + 2] = -hingeFriction * (w - (i == 0 ? 0 : state[n + 1 + i]));
      if (i < n - 1) {
        a[body][above] = 1;
        a[body + 1][above + 1] = 1;
        a[body + 2][above] = half * cos;
        a[body + 2][above + 1] = -half * sin;
        b[body + 2] += hingeFriction * (state[n + 3 + i] - w);
      }
      // The lower end of this segment accelerates like the cart or the upper end of the segment below.
      a[below][body] = 1;
      a[below][body + 2] = -half * cos;
      b[below] = -half * sin * w * w;
      a[below + 1][body + 1] = 1;
      a[below + 1][body + 2] = half * sin;
      b[below + 1] = -half * cos * w * w;
      if (i == 0) {
        a[below][0] = -1;
      } else {
        double sin0 = Math.sin(state[i]);
        double cos0 = Math.cos(state[i]);
        double w0 = state[n + 1 + i];
        a[below][body - 3] = -1;
        a[below][body - 1] = -half * cos0;
        b[below] -= half * sin0 * w0 * w0;
        a[below + 1][body - 2] = -1;
        a[below + 1][body - 1] = half * sin0;
        b[below + 1] -= half * cos0 * w0 * w0;
      }
    }
    double[] solution = Matrices.solve(a, b);
    var result = new double[n + 1];
    result[0] = solution[0];
    for (int i = 0; i < n; i++) {
      result[i + 1] = solution[3 + 3 * i];
    }
    return result;
  }

  private static int hinge(int segments, int number) {
    return 1 + 3 * segments + 2 * number;
  }

  /** Moves the state without friction by the midpoint method, in so many small steps. */
  static double[] move(double[] start, double force, double time, int steps) {
    double[] state = start.clone();
    double dt = time / steps;
    for (int s = 0; s < steps; s++) {
      double[] middle = advanced(state, state, accelerations(state, force, 0, 0), dt / 2);
      state = advanced(state, middle, accelerations(middle, force, 0, 0), dt);
    }
    return state;
  }

  private static double[] advanced(double[] from, double[] speeds, double[] accelerations, double dt) {
    double[] to = from.clone();
    int half = from.length / 2;
    for (int i = 0; i < half; i++) {
      to[i] += dt * speeds[half + i];
      to[half + i] += dt * accelerations[i];
    }
    return to;
  }
}
