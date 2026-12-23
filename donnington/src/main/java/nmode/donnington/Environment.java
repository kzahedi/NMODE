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
   * How the robot has moved since the start, apart from how well: from 0 to 1, one value for each of {@link
   * Task#traits}. With them, evolution can keep different ways of moving.
   */
  default List<Double> traits() {
    return List.of();
  }

  @Override
  default void close() {}
}
