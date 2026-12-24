package nmode.donnington;

import java.util.List;

/**
 * The score for walking on legs, as a building block for an {@link Experiment}: the way in metres, times how natural the
 * walk is. Say what the robot has and what matters; everything is optional except the way itself.
 *
 * <pre>
 * Walk walk = walk("body position 2").feet("contact *").joints("angle *").cruise(0.7);
 * </pre>
 *
 * The user guide describes each part under "Robots that walk".
 */
public final class Walk extends Experiment.Meter {
  private final Setup setup;
  private final Experiment.Sensor forward;
  private final boolean backwards;
  private Experiment.Sensor sideways;
  private double drift;
  private List<Experiment.Sensor> feet = List.of();
  private boolean alternate;
  private List<Experiment.Sensor> joints = List.of();
  private Experiment.Sensor height;
  private boolean rhythm;
  private List<Experiment.Sensor> tilts = List.of();
  private double cruise;
  private double bounce;
  private double stride;
  private double naturalness = 0.7;
  private double patience;

  private Walking walking;
  private double sum;

  Walk(Setup setup, Experiment.Sensor forward, boolean backwards) {
    this.setup = setup;
    this.forward = forward;
    this.backwards = backwards;
  }

  /** @param lost metres taken off for each metre away from the straight line */
  public Walk sideways(Experiment.Sensor position, double lost) {
    sideways = position;
    drift = lost;
    return this;
  }

  /** The contacts of the feet. */
  public Walk feet(List<Experiment.Sensor> contacts) {
    feet = contacts;
    return this;
  }

  /** Legs next to each other should take turns. The feet are then in pairs, left and right, from front to back. */
  public Walk alternating() {
    alternate = true;
    return this;
  }

  /** The angles of the joints, which should move smoothly. */
  public Walk joints(List<Experiment.Sensor> angles) {
    joints = angles;
    return this;
  }

  /** The height of the body, which should be steady. */
  public Walk height(Experiment.Sensor position) {
    height = position;
    return this;
  }

  /** The height should rise and fall evenly, so that every step is like the one before. */
  public Walk rhythm(boolean wanted) {
    rhythm = wanted;
    return this;
  }

  /** Angles of the body in degrees, which should stay the same. */
  public Walk tilts(List<Experiment.Sensor> angles) {
    tilts = angles;
    return this;
  }

  /** The speed in m/s from which on more does not count. */
  public Walk cruise(double speed) {
    cruise = speed;
    return this;
  }

  /** The length of a step in m from which on the full way counts. */
  public Walk stride(double length) {
    stride = length;
    return this;
  }

  /** A foot counts as on the ground for this many more seconds, so that a foot that bounces does not make many small steps. */
  public Walk bounce(double seconds) {
    bounce = seconds;
    return this;
  }

  /** How much of the way depends on the natural walk, from 0 to 1. Normally 0.7. */
  public Walk naturalness(double share) {
    naturalness = share;
    return this;
  }

  /** For {@link #stuck}: seconds without progress. */
  public Walk patience(double seconds) {
    patience = seconds;
    return this;
  }

  @Override
  void start() {
    walking =
        new Walking(
            new Walking.Settings(
                forward.number, backwards, number(sideways), drift, numbers(feet), numbers(joints), alternate, number(height), rhythm,
                numbers(tilts), cruise, steps(bounce), stride, naturalness, steps(patience)),
            setup.now, setup.stepsPerSecond);
  }

  private int steps(double seconds) {
    return (int) Math.round(seconds * setup.stepsPerSecond);
  }

  private static int number(Experiment.Sensor sensor) {
    return sensor == null ? -1 : sensor.number;
  }

  private static int[] numbers(List<Experiment.Sensor> sensors) {
    return sensors.stream().mapToInt(s -> s.number).toArray();
  }

  @Override
  void add() {
    sum += walking.step(setup.now);
  }

  /** The way that counts, in metres. */
  @Override
  public double value() {
    return sum;
  }

  /** Whether the robot has not got on for longer than the patience. */
  public boolean stuck() {
    return walking.stuck();
  }

  /** Share of the time that a foot is on the ground, from 0 to 1. */
  public double onTheGround() {
    return walking.groundShare();
  }

  /** How often each foot steps per second. */
  public double stepRate() {
    return walking.stepRate();
  }
}
