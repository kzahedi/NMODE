package nmode.brightwell;

import java.util.concurrent.CancellationException;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;

/** Runs the columns or rows of a grid. Each one writes only its own results, so the order does not matter. */
final class Tasks {
  private final int count;
  private final Monitor monitor;
  private int done;
  private boolean cancelled;

  private Tasks(int count, Monitor monitor) {
    this.count = count;
    this.monitor = monitor;
  }

  /** On all cores. */
  static void parallel(int count, Monitor monitor, IntConsumer task) {
    var tasks = new Tasks(count, monitor);
    IntStream.range(0, count).parallel().forEach(i -> tasks.run(i, task));
    tasks.finish();
  }

  /** One after the other, for calculations that continue where the last one ended. */
  static void inOrder(int count, Monitor monitor, IntConsumer task) {
    var tasks = new Tasks(count, monitor);
    for (int i = 0; i < count; i++) {
      tasks.run(i, task);
    }
    tasks.finish();
  }

  private void run(int index, IntConsumer task) {
    if (monitor.cancelled()) {
      synchronized (this) {
        cancelled = true;
      }
      return;
    }
    task.accept(index);
    synchronized (this) {
      done++;
      monitor.progress((double) done / count);
    }
  }

  private synchronized void finish() {
    if (cancelled) {
      throw new CancellationException("Cancelled after %d of %d parts".formatted(done, count));
    }
  }
}
