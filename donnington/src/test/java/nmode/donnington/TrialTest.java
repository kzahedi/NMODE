package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class TrialTest {
  /** One output neuron that does what the calculated controller does, with the sensors scaled to -1..1. */
  private static Network balancer(SegmentedPole pole, Transfer transfer) {
    double[] gains = Balancer.gains(pole.segments());
    var neurons = new ArrayList<NeuronGene>();
    var synapses = new ArrayList<SynapseGene>();
    for (int i = 0; i < gains.length; i++) {
      neurons.add(NeuronGene.of(NeuronType.INPUT));
      double weight = -gains[i] * pole.spec().sensors().get(i).max() / SegmentedPole.MAX_FORCE;
      // 2 * sigmoid(2 * x) - 1 = tanh(x)
      synapses.add(SynapseGene.of(i, gains.length, transfer == Transfer.SIGMOID ? 2 * weight : weight));
    }
    neurons.add(NeuronGene.of(NeuronType.OUTPUT));
    return new Network(Genome.of(transfer, neurons, synapses));
  }

  @ParameterizedTest
  @EnumSource(Transfer.class)
  void networkMadeByHandBalancesThePole(Transfer transfer) {
    for (int segments = 1; segments <= 2; segments++) {
      SegmentedPole pole = SegmentedPoleTest.pole(segments);
      Network network = balancer(pole, transfer);
      for (int seed = 0; seed < 20; seed++) {
        var trial = new Trial(network, pole, seed);
        double fitness = trial.finish();
        assertEquals(1000, trial.steps());
        assertTrue(fitness > 85 && fitness < 100, "fitness " + fitness);
        assertEquals(pole.force(), trial.motors()[0]);
        assertArrayEquals(SegmentedPoleTest.state(pole), trial.sensors());
      }
    }
  }

  @Test
  void trialCanBeRepeatedExactly() {
    SegmentedPole pole = SegmentedPoleTest.pole(1);
    Network network = balancer(pole, Transfer.TANH);
    for (boolean randomActivity : new boolean[] {false, true}) {
      double first = new Trial(network, pole, 3, randomActivity).finish();
      double other = new Trial(network, pole, 4, randomActivity).finish();
      assertNotEquals(first, other);
      assertEquals(first, new Trial(network, pole, 3, randomActivity).finish());
    }
  }

  @Test
  void networkStartsWithRandomActivity() {
    var neurons =
        List.of(
            NeuronGene.of(NeuronType.INPUT).withBias(0.25),
            NeuronGene.of(NeuronType.INPUT),
            NeuronGene.of(NeuronType.OUTPUT),
            NeuronGene.of(NeuronType.READ_BUFFER).withBias(0.5),
            NeuronGene.of(NeuronType.HIDDEN));
    var genome = new Genome(Transfer.TANH, SynapseMode.DYNAMIC, null, List.of(), neurons, List.of());
    var network = new Network(genome);
    SegmentedPole pole = SegmentedPoleTest.pole(1, "speeds", "false");
    double lowest = 1;
    double highest = -1;
    double highestLevel = 0;
    for (int seed = 0; seed < 300; seed++) {
      double[] start = new Trial(network, pole, seed).sensors();
      assertArrayEquals(start, new Trial(network, pole, seed, true).sensors());
      assertEquals(0, network.activation(0));
      for (int i = 2; i < 5; i++) {
        double activation = network.activation(i);
        lowest = Math.min(lowest, activation);
        highest = Math.max(highest, activation);
        assertEquals(i == 3 ? activation + 0.5 : Transfer.TANH.apply(activation), network.output(i));
        double level = i == 3 ? 0 : Math.max(network.transmitter(i), network.receptor(i));
        highestLevel = Math.max(highestLevel, level);
      }
      assertEquals(0, network.transmitter(3));
      assertEquals(1, network.receptor(3));
    }
    assertTrue(lowest > -1 && lowest < -0.98, "lowest " + lowest);
    assertTrue(highest < 1 && highest > 0.98, "highest " + highest);
    assertTrue(highestLevel < 0.5 && highestLevel > 0.49, "level " + highestLevel);
    new Trial(network, pole, 1);
    assertEquals(0, network.activation(2));
  }

  @Test
  void wrongNetworkAndEndAreReported() {
    SegmentedPole pole = SegmentedPoleTest.pole(1, "steps", "1");
    Network network = balancer(pole, Transfer.TANH);
    var e =
        assertThrows(
            IllegalArgumentException.class, () -> new Trial(network, SegmentedPoleTest.pole(2), 1));
    assertTrue(e.getMessage().contains("6 sensors"), e.getMessage());
    var trial = new Trial(network, pole, 1);
    trial.finish();
    assertThrows(IllegalStateException.class, trial::step);
  }
}
