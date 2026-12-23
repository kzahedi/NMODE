package nmode.donnington;

import java.util.List;

/**
 * A simulator with a task. One at a time: {@code reset}, then {@code step} until it is finished. Not safe for use by
 * several threads; every thread has its own.
 */
public interface Environment extends AutoCloseable {
  Spec spec();

  /** Starts anew. The same seed gives the same start. Returns the first sensor values. */
  double[] reset(long seed);

  /** One step with these motor values, in the units of the simulator. */
  Step step(double[] motors);

  /**
   * What the robot has done since the start, apart from how well: from 0 to 1, one value for each of {@link
   * Task#traits}. With them, evolution can keep different kinds of behaviour.
   */
  default List<Double> traits() {
    return List.of();
  }

  /** All sensors of the robot, also those that the network does not get. */
  default List<Channel> everything() {
    return spec().sensors();
  }

  /**
   * The present values of {@link #everything}.
   *
   * @param sensors what the last reset or step gave
   */
  default double[] everyValue(double[] sensors) {
    return sensors;
  }

  /** 1 if the task has no time. */
  default double stepsPerSecond() {
    return 1;
  }

  /** The simulator itself, if this only adds something to it. */
  default Environment inner() {
    return this;
  }

  @Override
  default void close() {}
}
