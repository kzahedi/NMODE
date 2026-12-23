package reference;

import isee.donnington.Channel;
import isee.donnington.Environment;
import isee.donnington.Parameter;
import isee.donnington.Spec;
import isee.donnington.Step;
import isee.donnington.Task;
import isee.donnington.Values;
import java.util.ArrayList;
import java.util.List;

/**
 * A task with one more motor that does nothing. The old program starts with two outputs, but its pole reads only the
 * first, so its networks carry an output that costs fitness and has no use.
 */
record UnusedOutput(Task task) implements Task {
  @Override
  public String name() {
    return task.name();
  }

  @Override
  public String description() {
    return task.description();
  }

  @Override
  public List<Parameter> parameters() {
    return task.parameters();
  }

  @Override
  public Environment create(Values values) {
    Environment inner = task.create(values);
    var motors = new ArrayList<>(inner.spec().motors());
    motors.add(new Channel("unused", -1, 1));
    var spec = new Spec(inner.spec().sensors(), motors);
    return new Environment() {
      @Override
      public Spec spec() {
        return spec;
      }

      @Override
      public double[] reset(long seed) {
        return inner.reset(seed);
      }

      @Override
      public Step step(double[] motors) {
        return inner.step(motors);
      }

      @Override
      public void close() {
        inner.close();
      }
    };
  }
}
