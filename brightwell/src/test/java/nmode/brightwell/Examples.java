package nmode.brightwell;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleUnaryOperator;

final class Examples {
  private Examples() {}

  /** One neuron that feeds itself. */
  static Genome single(Transfer transfer, double weight, double bias) {
    return Genome.of(
        transfer,
        List.of(NeuronGene.of(NeuronType.OUTPUT).withBias(bias)),
        List.of(SynapseGene.of(0, 0, weight)));
  }

  /** The chaotic network of two neurons by F. Pasemann. Synapse 0 is w11, neuron 0 is neuron 1. */
  static Genome chaos(double bias1) {
    return Genome.of(
        Transfer.SIGMOID,
        List.of(
            NeuronGene.of(NeuronType.OUTPUT).withBias(bias1), NeuronGene.of(NeuronType.OUTPUT).withBias(3)),
        List.of(SynapseGene.of(0, 0, -20), SynapseGene.of(1, 0, 6), SynapseGene.of(0, 1, -6)));
  }

  static Genome random(long seed) {
    var random = new Random(seed);
    var neurons = new ArrayList<NeuronGene>();
    int size = 4 + random.nextInt(6);
    for (int i = 0; i < size; i++) {
      NeuronType type = i < 2 ? NeuronType.INPUT : i < 3 ? NeuronType.OUTPUT : NeuronType.HIDDEN;
      neurons.add(NeuronGene.of(type).withBias(random.nextGaussian()).withKappa(i < 2 ? 0 : random.nextDouble() * 0.8));
    }
    var synapses = new ArrayList<SynapseGene>();
    for (int s = 0; s < size; s++) {
      for (int t = 2; t < size; t++) {
        if (random.nextDouble() < 0.4) {
          synapses.add(SynapseGene.of(s, t, 3 * random.nextGaussian()));
        }
      }
    }
    return Genome.of(seed % 2 == 0 ? Transfer.TANH : Transfer.SIGMOID, neurons, synapses);
  }

  /** Where the function is 0. It must have different signs at both ends. */
  static double root(DoubleUnaryOperator f, double low, double high) {
    boolean rising = f.applyAsDouble(high) > 0;
    for (int i = 0; i < 200; i++) {
      double middle = (low + high) / 2;
      if (f.applyAsDouble(middle) > 0 == rising) {
        high = middle;
      } else {
        low = middle;
      }
    }
    return low;
  }
}
