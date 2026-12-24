package nmode.donnington;

import java.util.Arrays;
import java.util.List;

/**
 * How well a robot with legs walks, in metres. It counts how far the robot gets along the track, less for drifting
 * sideways, and not more than at a comfortable speed. The full way counts only if the steps are long enough and the walk
 * looks natural: every foot is sometimes on the ground and sometimes in the air, at least half of the feet carry the
 * robot, neighbouring legs alternate, the joints move smoothly, and the body does not bob. All this is multiplied, so
 * standing still in a natural way earns nothing.
 *
 * <p>No pattern of steps is prescribed. Alternating neighbours is what the usual gaits of insects have in common; the
 * tripod is the one where it is perfect.
 */
final class Walking {
  /** A foot should be on the ground for at least this share of the time. */
  private static final double GROUND = 0.3;
  /** And in the air for at least this one. */
  private static final double AIR = 0.2;
  /** Of the joints: with this roughness the smoothness is one half. */
  private static final double ROUGH = 0.3;
  /** Of the body, up and down in m/s: with this the calmness is one half. */
  private static final double BOBBING = 0.3;
  /** Of the body, standard deviation of its tilt in degrees: with this only half of the way counts. */
  private static final double ROCKING = 8;
  /** Enough feet should carry the robot for this share of the time. */
  private static final double SUPPORT = 1;
  /** Alternation, see {@link #alternation}: what counts as none, and as perfect. */
  private static final double UNRELATED = 0.5;
  private static final double ALTERNATING = 0.9;

  /** Steps per second of one foot. */
  static final double USUAL_RATE = 0.5;
  /** Progress in m that counts as getting on, for {@link #stuck}. */
  private static final double PROGRESS = 0.2;

  /**
   * Sensors by their number.
   *
   * @param forward position along the track in m
   * @param backwards whether the robot should go to where this position becomes smaller
   * @param sideways position across the track, or -1
   * @param drift metres taken off for each metre sideways
   * @param feet contacts, 1 on the ground and 0 in the air
   * @param joints angles, from -1 to 1
   * @param alternate whether neighbouring legs should alternate. The feet are then in pairs, left and right, from front to
   *     back
   * @param height position of the body above the ground in m, which should be steady, or -1
   * @param rhythm whether the height should rise and fall evenly, see {@link Rhythm}
   * @param tilts angles of the body in degrees, which should stay the same
   * @param cruise speed in m/s from which on more does not count; 0 for no limit
   * @param bounce a foot counts as on the ground for this many more steps after it has left it, so a foot that bounces does
   *     not make many small steps. The more it bounces, the less the way counts
   * @param stride length of a step in m from which on the full way counts; 0 for any
   * @param naturalness how much of the way depends on the natural walk, from 0 to 1
   * @param patience the trial ends after this many steps without progress; 0 for never
   */
  record Settings(
      int forward, boolean backwards, int sideways, double drift, int[] feet, int[] joints, boolean alternate, int height, boolean rhythm, int[] tilts,
      double cruise, int bounce, double stride, double naturalness, int patience) {

    Settings {
      if (alternate && (feet.length < 2 || feet.length % 2 != 0)) {
        throw new IllegalArgumentException("alternate: the feet must be in pairs, left and right");
      }
      if (rhythm && height < 0) {
        throw new IllegalArgumentException("rhythm: needs the height of the body");
      }
    }
  }

  private final Settings settings;
  private final double stepsPerSecond;
  private final double startForward;
  private final double startSideways;
  private final int[] grounded;
  private double[] last;
  private double[] before;
  /** Of each foot, steps since it was on the ground. */
  private final int[] sinceContact;
  private final boolean[] down;
  private int samples;
  private int contacts;
  private int touchdowns;
  private int carried;
  private double roughness;
  private double alternating;
  private double bobbing;
  private final Rhythm rhythm;
  private final double[] tiltMean;
  private final double[] tiltSquares;
  private double score;
  private double furthest;
  private int since;

  /**
   * @param sensors all of them at the start of the trial
   * @param stepsPerSecond how often the sensors come
   */
  Walking(Settings settings, double[] sensors, double stepsPerSecond) {
    this.settings = settings;
    this.stepsPerSecond = stepsPerSecond;
    startForward = sensors[settings.forward()];
    startSideways = settings.sideways() < 0 ? 0 : sensors[settings.sideways()];
    grounded = new int[settings.feet().length];
    last = sensors;
    rhythm = settings.rhythm() ? new Rhythm(stepsPerSecond) : null;
    tiltMean = new double[settings.tilts().length];
    tiltSquares = new double[tiltMean.length];
    sinceContact = new int[grounded.length];
    down = new boolean[grounded.length];
    for (int i = 0; i < down.length; i++) {
      down[i] = sensors[settings.feet()[i]] > 0.5;
      sinceContact[i] = down[i] ? 0 : settings.bounce() + 1;
    }
  }

  /** The points for this step, so that all together are the score of the trial. */
  double step(double[] sensors) {
    samples++;
    int carrying = 0;
    for (int i = 0; i < grounded.length; i++) {
      if (sensors[settings.feet()[i]] > 0.5) {
        sinceContact[i] = 0;
        contacts++;
      } else {
        sinceContact[i]++;
      }
      boolean now = sinceContact[i] <= settings.bounce();
      if (now) {
        carrying++;
        grounded[i]++;
        if (!down[i]) {
          touchdowns++;
        }
      }
      down[i] = now;
    }
    if (2 * carrying >= grounded.length) {
      carried++;
    }
    if (settings.alternate()) {
      alternating += alternation();
    }
    if (settings.height() >= 0) {
      bobbing += Math.abs(sensors[settings.height()] - last[settings.height()]);
    }
    if (rhythm != null) {
      rhythm.add(sensors[settings.height()]);
    }
    for (int i = 0; i < tiltMean.length; i++) {
      double tilt = sensors[settings.tilts()[i]];
      double difference = tilt - tiltMean[i];
      tiltMean[i] += difference / samples;
      tiltSquares[i] += difference * (tilt - tiltMean[i]);
    }
    if (before != null) {
      for (int joint : settings.joints()) {
        roughness += Math.abs(sensors[joint] - 2 * last[joint] + before[joint]);
      }
    }
    before = last;
    last = sensors;
    double way = (settings.backwards() ? -1 : 1) * (sensors[settings.forward()] - startForward);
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
    double counted = settings.cruise() > 0 ? Math.min(way, settings.cruise() * samples / stepsPerSecond) : way;
    double progress = counted - settings.drift() * sideways;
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

  /**
   * From 0 to 1. The parts that make a gait are multiplied, because none of them can replace another one: all feet are
   * used, enough of them carry the robot, neighbours alternate, they do not bounce, every step is like the
   * one before, and the body does not rock.
   */
  private double natural() {
    double natural = 1;
    if (grounded.length > 0) {
      double all = 0;
      double least = 1;
      int held = 0;
      for (int steps : grounded) {
        double ground = steps / (double) samples;
        double use = Math.min(1, ground / GROUND) * Math.min(1, (1 - ground) / AIR);
        all += use;
        least = Math.min(least, use);
        held += steps;
      }
      natural *= (all / grounded.length + least) / 2;
      natural *= Math.min(1, carried / (double) samples / SUPPORT);
      natural *= contacts / (double) Math.max(1, held);
    }
    if (settings.alternate()) {
      natural *= Math.clamp((alternating / samples - UNRELATED) / (ALTERNATING - UNRELATED), 0, 1);
    }
    if (rhythm != null) {
      natural *= rhythm.evenness();
    }
    double calm = 0;
    int parts = 0;
    if (settings.joints().length > 0) {
      double mean = roughness / settings.joints().length / Math.max(1, samples - 1) * stepsPerSecond;
      calm += 1 / (1 + mean / ROUGH);
      parts++;
    }
    if (settings.height() >= 0) {
      calm += 1 / (1 + bobbing / samples * stepsPerSecond / BOBBING);
      parts++;
    }
    if (tiltMean.length > 0) {
      double variance = 0;
      for (double squares : tiltSquares) {
        variance += squares / samples;
      }
      natural *= 1 / (1 + Math.sqrt(variance) / ROCKING);
    }
    return parts == 0 ? natural : natural * calm / parts;
  }

  /**
   * Of legs next to each other and opposite each other: 1 if one is on the ground and the other in the air, one half if
   * both are on the ground, 0 if both are in the air.
   */
  private double alternation() {
    double sum = 0;
    int pairs = 0;
    for (int i = 0; i < down.length; i++) {
      if (i % 2 == 0) {
        sum += alternation(down[i], down[i + 1]);
        pairs++;
      }
      if (i + 2 < down.length) {
        sum += alternation(down[i], down[i + 2]);
        pairs++;
      }
    }
    return sum / pairs;
  }

  private static double alternation(boolean one, boolean other) {
    return one != other ? 1 : one ? 0.5 : 0;
  }

  /** The meaning of {@link #traits}, if no {@link Measure}s are set. */
  static final List<Trait> TRAITS =
      List.of(new Trait("Feet on the ground", 0, 1, false), new Trait("Steps per second", 0, USUAL_RATE, true));

  /** What tells one gait from another: how long the feet are on the ground, and how often they step. */
  List<Double> traits() {
    return List.of(groundShare(), TRAITS.get(1).share(stepRate()));
  }

  double groundShare() {
    return Arrays.stream(grounded).sum() / (double) Math.max(1, grounded.length) / Math.max(1, samples);
  }

  /** Of one foot, per second. */
  double stepRate() {
    return touchdowns / (double) Math.max(1, grounded.length) / Math.max(1, samples) * stepsPerSecond;
  }

  /** Whether the robot has not got on for too long. */
  boolean stuck() {
    return settings.patience() > 0 && since >= settings.patience();
  }
}
