package nmode.windsor;

import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Brings news from other threads to the window, but not more often than it can show them. However many requests come in
 * between, the action runs once, so nothing piles up during a fast evolution.
 */
final class Later implements AutoCloseable {
  private final ScheduledThreadPoolExecutor clock =
      new ScheduledThreadPoolExecutor(
          1, Thread.ofPlatform().daemon().name("later").factory(), new ThreadPoolExecutor.DiscardPolicy());
  private final AtomicBoolean waiting = new AtomicBoolean();
  private final Executor window;
  private final long milliseconds;
  private final Runnable action;

  /** @param window runs something in the thread of the window */
  Later(Executor window, long milliseconds, Runnable action) {
    this.window = window;
    this.milliseconds = milliseconds;
    this.action = action;
  }

  /** From any thread. */
  void request() {
    if (waiting.compareAndSet(false, true)) {
      clock.schedule(
          () ->
              window.execute(
                  () -> {
                    waiting.set(false);
                    action.run();
                  }),
          milliseconds,
          TimeUnit.MILLISECONDS);
    }
  }

  @Override
  public void close() {
    clock.shutdownNow();
  }
}
