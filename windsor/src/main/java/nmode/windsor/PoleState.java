package nmode.windsor;

import nmode.donnington.Environment;
import nmode.donnington.OldPole;
import nmode.donnington.SegmentedPole;

/**
 * A cart with its pole at one moment, for the drawing.
 *
 * @param angles of each segment from upright, in rad, the lowest first
 * @param track how far the cart can go to each side, in m
 */
record PoleState(
    double x, double[] angles, double force, double maxForce, double track, double angleLimit, boolean failed) {
  static final double LENGTH = 1;

  /** Returns null if the simulator is not a pole. */
  static PoleState of(Environment environment) {
    return switch (environment) {
      case SegmentedPole pole -> {
        double[] angles = new double[pole.segments()];
        for (int i = 0; i < angles.length; i++) {
          angles[i] = pole.angle(i);
        }
        yield new PoleState(
            pole.x(), angles, pole.force(), SegmentedPole.MAX_FORCE, SegmentedPole.TRACK, pole.angleLimit(),
            pole.failed());
      }
      // It keeps its limits to itself, but they are the ranges of its sensors and its motor.
      case OldPole pole ->
          new PoleState(
              pole.x(), new double[] {pole.angle()}, pole.force(), pole.spec().motors().getFirst().max(),
              pole.spec().sensors().get(0).max(), pole.spec().sensors().get(1).max(), pole.failed());
      default -> null;
    };
  }

  boolean leftTheTrack() {
    return failed && Math.abs(x) >= track;
  }
}
