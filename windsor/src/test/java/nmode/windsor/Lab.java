package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.donnington.Channel;
import nmode.donnington.Environment;
import nmode.donnington.Parameter;
import nmode.donnington.Spec;
import nmode.donnington.Step;
import nmode.donnington.Task;
import nmode.donnington.Values;
import nmode.wallingford.EvolutionSettings;
import nmode.wallingford.NetworkPlan;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** A small task whose simulator can be slow or broken: the motor should show the sensor. */
final class Lab implements Task {
  final AtomicInteger open = new AtomicInteger();
  volatile boolean broken;
  /** Milliseconds per step. */
  volatile int slow;

  @Override
  public String name() {
    return "lab";
  }

  @Override
  public String description() {
    return "The motor follows the sensor";
  }

  @Override
  public List<Parameter> parameters() {
    return List.of(
        Parameter.whole("steps", "How long", 1, 1_000_000, 20),
        Parameter.number("start", "Where", 0, 1, 0.5),
        Parameter.onOff("wild", "Whether", false));
  }

  @Override
  public Environment create(Values values) {
    if (values.number("start") == 0.13) {
      throw new IllegalArgumentException("start must not be 0.13");
    }
    open.incrementAndGet();
    int steps = values.whole("steps");
    return new Environment() {
      private int now;
      private double sensor;

      @Override
      public Spec spec() {
        return new Spec(List.of(new Channel("light", -2, 2)), List.of(new Channel("wheel", -4, 4)));
      }

      @Override
      public double[] reset(long seed) {
        now = 0;
        sensor = (seed % 100) / 50.0;
        return new double[] {sensor};
      }

      @Override
      public Step step(double[] motors) {
        if (broken) {
          throw new IllegalStateException("The simulator crashed");
        }
        if (slow > 0) {
          try {
            Thread.sleep(slow);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        }
        double reward = 1 - Math.abs(motors[0] / 4 - sensor / 2);
        sensor = 2 * Math.sin(now++ * 0.3);
        return new Step(new double[] {sensor}, reward, now == steps);
      }

      @Override
      public void close() {
        open.decrementAndGet();
      }
    };
  }

  RunConfig config(Map<String, String> settings) {
    return new RunConfig(
        5, this, new Values(parameters(), settings), NetworkPlan.STANDARD,
        EvolutionSettings.of(Map.of("populationSize", "12", "synapseCost", "0.01", "neuronCost", "0.01")));
  }

  static void until(String what, BooleanSupplier condition) throws InterruptedException {
    long end = System.nanoTime() + 20_000_000_000L;
    while (!condition.getAsBoolean()) {
      assertTrue(System.nanoTime() < end, "Waited in vain until " + what);
      Thread.sleep(2);
    }
  }

  /** A generation in which everyone is new and has the parent {@code id - size}. */
  static List<Entry> generation(int number, int size) {
    var all = new ArrayList<Entry>();
    for (int i = 0; i < size; i++) {
      long id = (long) (number - 1) * size + i;
      all.add(new Entry(number, id, number == 1 ? -1 : id - size, number, size - i, size - i, 1, i % 5, i % 9));
    }
    return all;
  }
}
