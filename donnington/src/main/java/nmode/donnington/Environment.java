package nmode.donnington;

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

  @Override
  default void close() {}
}
