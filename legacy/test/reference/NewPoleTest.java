package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import Evolution.Pole.Pole;
import cholsey.Net;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Transferfunction;
import isee.cholsey.Genome;
import isee.cholsey.Network;
import isee.cholsey.NeuronGene;
import isee.cholsey.SynapseGene;
import isee.cholsey.Transfer;
import isee.donnington.OldPole;
import isee.donnington.Task;
import isee.donnington.Tasks;
import isee.donnington.Trial;
import isee.donnington.Values;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SplittableRandom;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The task old-pole beside the old demo: random networks with hidden neurons, equal to the last bit. */
class NewPoleTest {
  private static final int TRIALS = 2000;

  private static PrintStream out;

  @BeforeAll
  static void silence() {
    out = Old.silence();
  }

  @AfterAll
  static void restore() {
    System.setOut(out);
  }

  @Test
  void evaluatesLikeTheOldDemo() {
    var random = new Random(7);
    Task task = Tasks.named("old-pole");
    int complete = 0;
    int longest = 0;
    for (int n = 0; n < TRIALS; n++) {
      boolean tanh = n % 2 == 0;
      boolean speeds = n % 6 < 4;
      int warmUp = n % 3 == 0 ? 50 : 0;
      int inputs = speeds ? 4 : 2;
      int hidden = random.nextInt(4);

      var old = new Net();
      old.setTransferfunction(tanh ? Transferfunction.TANH : Transferfunction.SIGM);
      var neurons = new ArrayList<NeuronGene>();
      var synapses = new ArrayList<SynapseGene>();
      for (int i = 0; i < inputs + 1 + hidden; i++) {
        NeuronType type = i < inputs ? NeuronType.INPUT : i == inputs ? NeuronType.OUTPUT : NeuronType.HIDDEN;
        var neuron = old.addNeuron(type);
        double bias = i < inputs ? 0 : 0.05 * random.nextGaussian();
        neuron.setBias(bias);
        neurons.add(
            NeuronGene.of(
                    i < inputs
                        ? isee.cholsey.NeuronType.INPUT
                        : i == inputs ? isee.cholsey.NeuronType.OUTPUT : isee.cholsey.NeuronType.HIDDEN)
                .withBias(bias));
      }
      // Near a controller that works, plus a few random connections.
      double[] good = {0.5, 4, 1, 1};
      for (int i = 0; i < inputs; i++) {
        connect(old, synapses, i, inputs, (tanh ? 1 : 2) * (good[i] + 0.4 * random.nextGaussian()));
      }
      for (int i = 0; i < 3 * hidden; i++) {
        int target = inputs + random.nextInt(1 + hidden);
        connect(old, synapses, random.nextInt(neurons.size()), target, 0.3 * random.nextGaussian());
      }

      Values values =
          new Values(task.parameters(), Map.of("speeds", "" + speeds, "steps", "1000", "warmUp", "" + warmUp));
      var environment = (OldPole) task.create(values);
      Genome genome = Genome.of(tanh ? Transfer.TANH : Transfer.SIGMOID, neurons, synapses);
      long seed = random.nextLong();
      var trial = new Trial(new Network(genome), environment, seed, true);

      // The old code draws its start itself, so it gets generators with the same numbers.
      Pole pole = Old.pole(0);
      pole.setTimeMaxNr(1000 + warmUp);
      pole.setTimeTestNr(1000);
      Old.set(pole, "rand", likeSplittable(seed));
      double[] draws = new double[3 * neurons.size()];
      for (int i = inputs; i < neurons.size(); i++) {
        draws[3 * (i - inputs)] = (trial.network().activation(i) + 1) / 2;
      }
      Old.set(old, "random", list(draws));
      pole.evaluate(old);

      double fitness = trial.finish();
      assertEquals((int) pole.getSimTime(), trial.steps(), "steps of trial " + n);
      assertEquals(pole.getLocCar(), environment.x(), "x of trial " + n);
      assertEquals(pole.getAngPole(), environment.angle(), "angle of trial " + n);
      assertEquals(pole.getRateLocCar(), environment.xSpeed(), "x speed of trial " + n);
      assertEquals(pole.getRateAngPole(), environment.angleSpeed(), "angle speed of trial " + n);
      // The cost is taken from the last reward and not from the sum, so the last digit may differ.
      assertEquals(pole.getOutputPerf(), fitness, 1e-12 * Math.max(1, Math.abs(fitness)), "fitness of trial " + n);
      complete += environment.failed() ? 0 : 1;
      longest = Math.max(longest, trial.steps());
    }
    assertEquals(1050, longest);
    assertTrue(complete > TRIALS / 5 && complete < TRIALS, "complete trials: " + complete);
  }

  private static void connect(Net old, List<SynapseGene> synapses, int source, int target, double weight) {
    old.addSynapse(old.getNeuron(source), old.getNeuron(target), weight, ProcessMode.DYNAMIC);
    synapses.add(SynapseGene.of(source, target, weight));
  }

  private static Random likeSplittable(long seed) {
    var numbers = new SplittableRandom(seed);
    return list(numbers.nextDouble(), numbers.nextDouble());
  }

  private static Random list(double... values) {
    double[] all = Arrays.copyOf(values, values.length);
    return new Random() {
      private int next;

      @Override
      public double nextDouble() {
        return all[next++];
      }
    };
  }
}
