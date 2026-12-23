package nmode.donnington;

import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * The network has to say whether an odd number of its inputs is on: XOR for two inputs. A small task with a known
 * answer that no network without hidden neurons or feedback can solve.
 *
 * <p>Every pattern of inputs comes once per trial, in random order. It stays for some steps, and only the last of
 * them count, because the signal needs time to pass the network. The network is not reset in between. The parity
 * simulator of the original ISEE only read patterns from a file, which is lost, and left the fitness to the user; so
 * patterns, settling and fitness are new here.
 */
public final class Parity implements Environment {
  private static final double ON = 1;
  private static final double OFF = -1;

  static final List<Parameter> PARAMETERS =
      List.of(
          Parameter.whole("inputs", "Number of inputs; a trial shows all 2^inputs patterns", 1, 10, 2),
          Parameter.whole("settle", "Steps after a new pattern that do not count", 0, 1000, 10),
          Parameter.whole("hold", "Steps after that in which the output counts", 1, 1000, 5));

  private final Spec spec;
  private final int inputs;
  private final int settle;
  private final int hold;
  private final int[] order;
  private int steps;
  private boolean finished = true;

  public Parity(Values values) {
    inputs = values.whole("inputs");
    settle = values.whole("settle");
    hold = values.whole("hold");
    order = new int[1 << inputs];
    spec =
        new Spec(
            IntStream.rangeClosed(1, inputs).mapToObj(i -> new Channel("input " + i, OFF, ON)).toList(),
            List.of(new Channel("parity", OFF, ON)));
  }

  @Override
  public Spec spec() {
    return spec;
  }

  @Override
  public double[] reset(long seed) {
    var random = new SplittableRandom(seed);
    for (int i = 0; i < order.length; i++) {
      int other = random.nextInt(i + 1);
      order[i] = order[other];
      order[other] = i;
    }
    steps = 0;
    finished = false;
    return sensors();
  }

  /** The output is judged against the pattern that the network has just seen. At most 100 points in all. */
  @Override
  public Step step(double[] motors) {
    if (finished) {
      throw new IllegalStateException("Finished; reset first");
    }
    double reward = 0;
    if (steps % (settle + hold) >= settle) {
      double right = 1 - Math.abs(motors[0] - target()) / 2;
      // Not a number counts as wrong.
      reward = right > 0 ? 100 * right / (hold * order.length) : 0;
    }
    steps++;
    finished = steps == order.length * (settle + hold);
    return new Step(sensors(), reward, finished);
  }

  private double[] sensors() {
    double[] sensors = new double[inputs];
    for (int i = 0; i < inputs; i++) {
      sensors[i] = (pattern() >> i & 1) == 1 ? ON : OFF;
    }
    return sensors;
  }

  /** The present pattern: bit i is input i. After the end, the last one. */
  public int pattern() {
    return order[Math.min(steps / (settle + hold), order.length - 1)];
  }

  /** The right answer for the present pattern: 1 if an odd number of inputs is on, otherwise -1. */
  public double target() {
    return Integer.bitCount(pattern()) % 2 == 1 ? ON : OFF;
  }
}
