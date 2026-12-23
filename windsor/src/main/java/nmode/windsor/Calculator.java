package nmode.windsor;

import nmode.brightwell.Monitor;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.ReadOnlyDoubleWrapper;

/**
 * Does one calculation at a time away from the window. A new one cancels the old one, whose results never reach the
 * window. Only for the thread of the window.
 */
final class Calculator implements AutoCloseable {
  /** Called in another thread. */
  interface Work {
    /** @param show brings a result into the window, if this is still the newest calculation */
    void run(Monitor monitor, Consumer<Runnable> show) throws Exception;
  }

  private final class Task implements Monitor {
    private volatile boolean cancelled;
    private volatile double done;

    @Override
    public void progress(double fraction) {
      done = fraction;
      later.request();
    }

    @Override
    public boolean cancelled() {
      return cancelled;
    }
  }

  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("analysis").factory());
  /** The parallel streams of brightwell stay in the pool in which they are started. */
  private final ForkJoinPool pool;
  private final Executor window;
  private final Later later;
  private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper();
  private final ReadOnlyDoubleWrapper progress = new ReadOnlyDoubleWrapper();
  private Task current;

  Calculator(int threads, Executor window) {
    pool = new ForkJoinPool(threads);
    this.window = window;
    later = new Later(window, 50, () -> progress.set(current == null ? 0 : current.done));
  }

  void start(Work work, Consumer<String> failed) {
    cancel();
    var task = new Task();
    current = task;
    busy.set(true);
    progress.set(0);
    try {
      worker.execute(() -> run(task, work, failed));
    } catch (RejectedExecutionException e) {
      end(task); // The window is closing.
    }
  }

  private void run(Task task, Work work, Consumer<String> failed) {
    if (task.cancelled) {
      return;
    }
    String problem = null;
    try {
      pool.submit(
              () -> {
                work.run(task, result -> window.execute(() -> ifCurrent(task, result)));
                return null;
              })
          .get();
    } catch (InterruptedException | CancellationException e) {
      return;
    } catch (Exception e) {
      Throwable cause = e;
      while (cause.getCause() != null && !(cause instanceof CancellationException)) {
        cause = cause.getCause();
      }
      problem = cause instanceof CancellationException ? null : Words.problem(cause);
    }
    String why = problem;
    window.execute(
        () ->
            ifCurrent(
                task,
                () -> {
                  end(task);
                  if (why != null) {
                    failed.accept(why);
                  }
                }));
  }

  private void ifCurrent(Task task, Runnable action) {
    if (task == current) {
      action.run();
    }
  }

  private void end(Task task) {
    task.cancelled = true;
    current = null;
    busy.set(false);
  }

  void cancel() {
    if (current != null) {
      end(current);
    }
  }

  ReadOnlyBooleanProperty busy() {
    return busy.getReadOnlyProperty();
  }

  /** From 0 to 1. */
  ReadOnlyDoubleProperty progress() {
    return progress.getReadOnlyProperty();
  }

  @Override
  public void close() {
    cancel();
    later.close();
    worker.shutdownNow();
    pool.shutdownNow();
    try {
      pool.awaitTermination(2, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
