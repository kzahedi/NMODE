package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ParityTest {
  private static Parity parity(int inputs, int settle, int hold) {
    var given = Map.of("inputs", "" + inputs, "settle", "" + settle, "hold", "" + hold);
    return new Parity(new Values(Parity.PARAMETERS, given));
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 5})
  void everyPatternComesOnceAndTheRightAnswerGives100(int inputs) {
    var parity = parity(inputs, 3, 2);
    double[] sensors = parity.reset(1);
    var seen = new HashSet<Integer>();
    double fitness = 0;
    int steps = 0;
    for (boolean finished = false; !finished; steps++) {
      int pattern = 0;
      double product = -1;
      for (int i = 0; i < inputs; i++) {
        pattern |= sensors[i] > 0 ? 1 << i : 0;
        product *= -sensors[i];
      }
      seen.add(pattern);
      assertEquals(product, parity.target());
      // Wrong while it does not count, right when it does.
      Step step = parity.step(new double[] {steps % 5 < 3 ? -product : product});
      fitness += step.reward();
      sensors = step.sensors();
      finished = step.finished();
    }
    assertEquals(1 << inputs, seen.size());
    assertEquals(5 << inputs, steps);
    assertEquals(100, fitness, 1e-9);
  }

  @Test
  void ignoringTheInputsGivesHalf() {
    for (double answer : new double[] {-1, 0, 1}) {
      var parity = parity(3, 2, 2);
      parity.reset(1);
      double fitness = 0;
      boolean finished = false;
      while (!finished) {
        Step step = parity.step(new double[] {answer});
        fitness += step.reward();
        finished = step.finished();
      }
      assertEquals(50, fitness, 1e-9);
    }
    var broken = parity(1, 0, 1);
    broken.reset(1);
    assertEquals(0, broken.step(new double[] {Double.NaN}).reward());
  }

  /** One hidden neuron for "both on", one for "both off"; the output is on if neither is. */
  @Test
  void networkMadeByHandSolvesTwoInputs() {
    var input = NeuronGene.of(NeuronType.INPUT);
    var hidden = NeuronGene.of(NeuronType.HIDDEN).withBias(-10);
    var neurons = List.of(input, input, NeuronGene.of(NeuronType.OUTPUT).withBias(-10), hidden, hidden);
    var synapses =
        List.of(
            SynapseGene.of(0, 3, 10),
            SynapseGene.of(1, 3, 10),
            SynapseGene.of(0, 4, -10),
            SynapseGene.of(1, 4, -10),
            SynapseGene.of(3, 2, -10),
            SynapseGene.of(4, 2, -10));
    var network = new Network(Genome.of(Transfer.TANH, neurons, synapses));
    for (int seed = 0; seed < 10; seed++) {
      assertEquals(100, new Trial(network, parity(2, 1, 3), seed).finish(), 0.01);
    }
    // Without time to settle, the answer to a new pattern comes too late.
    assertTrue(new Trial(network, parity(2, 0, 1), 1).finish() < 90);
  }

  @Test
  void seedDecidesOnTheOrder() {
    var parity = parity(4, 0, 1);
    var used = parity(4, 0, 1);
    used.reset(8);
    used.step(new double[1]);
    assertArrayEquals(order(parity, 3), order(used, 3));
    assertFalse(Arrays.equals(order(parity, 3), order(parity, 4)));
  }

  private static int[] order(Parity parity, long seed) {
    parity.reset(seed);
    int[] order = new int[16];
    for (int i = 0; i < 16; i++) {
      order[i] = parity.pattern();
      parity.step(new double[1]);
    }
    return order;
  }
}
