package nmode.brightwell;

/**
 * Follows a long calculation. The methods are called from several threads, {@link #progress} never from two at once.
 * A cancelled calculation throws a {@link java.util.concurrent.CancellationException}, after all its threads have
 * stopped.
 */
public interface Monitor {
  Monitor NONE = new Monitor() {};

  /** @param fraction what is done, rising to 1 */
  default void progress(double fraction) {}

  /** Asked often, so it must be fast. */
  default boolean cancelled() {
    return false;
  }
}
