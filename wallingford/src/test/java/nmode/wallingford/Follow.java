package nmode.wallingford;

import nmode.donnington.Channel;
import nmode.donnington.Environment;
import nmode.donnington.Parameter;
import nmode.donnington.Spec;
import nmode.donnington.Step;
import nmode.donnington.Task;
import nmode.donnington.Values;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;

/** A small task for tests: the motor has to show the negative of the sensor. At most 100 points. */
final class Follow implements Task {
  /** Counts the simulators, and makes every n-th step of all of them fail if it is not 0. */
  final AtomicInteger created = new AtomicInteger();

  final AtomicInteger closed = new AtomicInteger();
  final AtomicInteger steps = new AtomicInteger();
  int failEvery;

  @Override
  public String name() {
    return "follow";
  }

  @Override
  public String description() {
    return "The motor has to show the negative of the sensor";
  }

  @Override
  public List<Parameter> parameters() {
    return List.of(Parameter.whole("steps", "Steps per trial", 1, 1000, 20));
  }

  @Override
  public Environment create(Values values) {
    created.incrementAndGet();
    int length = values.whole("steps");
    return new Environment() {
      private SplittableRandom random;
      private double target;
      private int step;
      private double side;

      @Override
      public Spec spec() {
        return new Spec(List.of(new Channel("sensor", -1, 1)), List.of(new Channel("motor", -1, 1)));
      }

      @Override
      public double[] reset(long seed) {
        random = new SplittableRandom(seed);
        step = 0;
        side = 0;
        return next();
      }

      @Override
      public Step step(double[] motors) {
        if (failEvery != 0 && steps.incrementAndGet() % failEvery == 0) {
          throw new IllegalStateException("simulator crashed");
        }
        double reward = 100.0 / length * (1 - Math.abs(motors[0] + target) / 2);
        step++;
        side += motors[0];
        return new Step(next(), reward, step == length);
      }

      private double[] next() {
        target = random.nextDouble() * 1.4 - 0.7;
        return new double[] {target};
      }

      /** Whether it moved more to one side, and nothing useful. */
      @Override
      public List<Double> traits() {
        return List.of(side / length / 2 + 0.5, 0.3);
      }

      @Override
      public void close() {
        closed.incrementAndGet();
      }
    };
  }
}
