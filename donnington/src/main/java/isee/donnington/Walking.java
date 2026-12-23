package isee.donnington;

/**
 * How well a robot with legs walks, in metres. It counts how far the robot gets along the track, less for drifting
 * sideways. The full way counts only if the steps are long enough and the walk looks natural: every foot is sometimes on
 * the ground and sometimes in the air, at least half of the feet carry the robot, and the joints move smoothly. All this
 * is multiplied, so standing still in a natural way earns nothing.
 *
 * <p>No pattern of steps is prescribed.
 */
final class Walking {
  /** A foot should be on the ground for at least this share of the time. */
  private static final double GROUND = 0.3;
  /** And in the air for at least this one. */
  private static final double AIR = 0.2;
  /** Of the joints: with this roughness the smoothness is one half. */
  private static final double ROUGH = 0.3;

  private static final double STEPS_PER_SECOND = 50;
  /** Progress in m that counts as getting on, for {@link #stuck}. */
  private static final double PROGRESS = 0.2;

  /**
   * Sensors by their number.
   *
   * @param forward position along the track in m
   * @param sideways position across the track, or -1
   * @param drift metres taken off for each metre sideways
   * @param feet contacts, 1 on the ground and 0 in the air
   * @param joints angles, from -1 to 1
   * @param stride length of a step in m from which on the full way counts; 0 for any
   * @param naturalness how much of the way depends on the natural walk, from 0 to 1
   * @param patience the trial ends after this many steps without progress; 0 for never
   */
  record Settings(
      int forward, int sideways, double drift, int[] feet, int[] joints, double stride, double naturalness,
      int patience) {}

  private final Settings settings;
  private final double startForward;
  private final double startSideways;
  private final int[] grounded;
  private double[] last;
  private double[] before;
  private int samples;
  private int touchdowns;
  private int carried;
  private double roughness;
  private double score;
  private double furthest;
  private int since;

  /** @param sensors all of them at the start of the trial */
  Walking(Settings settings, double[] sensors) {
    this.settings = settings;
    startForward = sensors[settings.forward()];
    startSideways = settings.sideways() < 0 ? 0 : sensors[settings.sideways()];
    grounded = new int[settings.feet().length];
    last = sensors;
  }

  /** The points for this step, so that all together are the score of the trial. */
  double step(double[] sensors) {
    samples++;
    int down = 0;
    for (int i = 0; i < grounded.length; i++) {
      int foot = settings.feet()[i];
      if (sensors[foot] > 0.5) {
        down++;
        grounded[i]++;
        if (last[foot] <= 0.5) {
          touchdowns++;
        }
      }
    }
    if (2 * down >= grounded.length) {
      carried++;
    }
    if (before != null) {
      for (int joint : settings.joints()) {
        roughness += Math.abs(sensors[joint] - 2 * last[joint] + before[joint]);
      }
    }
    before = last;
    last = sensors;
    double way = sensors[settings.forward()] - startForward;
    since++;
    if (way > furthest + PROGRESS) {
      furthest = way;
      since = 0;
    }
    double now = score(way);
    double points = now - score;
    score = now;
    return points;
  }

  private double score(double way) {
    double sideways = settings.sideways() < 0 ? 0 : Math.abs(last[settings.sideways()] - startSideways);
    double progress = way - settings.drift() * sideways;
    if (progress <= 0) {
      return progress;
    }
    double share = 1 - settings.naturalness() + settings.naturalness() * natural();
    return progress * stride(way) * share;
  }

  private double stride(double way) {
    if (settings.stride() <= 0 || grounded.length == 0) {
      return 1;
    }
    double steps = Math.max(1, touchdowns / (double) grounded.length);
    return Math.min(1, way / steps / settings.stride());
  }

  private double natural() {
    double sum = 0;
    int parts = 0;
    if (grounded.length > 0) {
      double all = 0;
      double least = 1;
      for (int steps : grounded) {
        double ground = steps / (double) samples;
        double use = Math.min(1, ground / GROUND) * Math.min(1, (1 - ground) / AIR);
        all += use;
        least = Math.min(least, use);
      }
      sum += (all / grounded.length + least) / 2 + carried / (double) samples;
      parts += 2;
    }
    if (settings.joints().length > 0) {
      double mean = roughness / settings.joints().length / Math.max(1, samples - 1) * STEPS_PER_SECOND;
      sum += 1 / (1 + mean / ROUGH);
      parts++;
    }
    return parts == 0 ? 1 : sum / parts;
  }

  /** Whether the robot has not got on for too long. */
  boolean stuck() {
    return settings.patience() > 0 && since >= settings.patience();
  }
}
