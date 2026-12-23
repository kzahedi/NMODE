package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Networks for the tests of the analysis. */
final class Nets {
  private Nets() {}

  /** The chaotic network of two neurons by F. Pasemann. */
  static Genome chaos() {
    return Genome.of(
        Transfer.SIGMOID,
        List.of(NeuronGene.of(NeuronType.OUTPUT).withBias(-2.6), NeuronGene.of(NeuronType.OUTPUT).withBias(3)),
        List.of(SynapseGene.of(0, 0, -20), SynapseGene.of(1, 0, 6), SynapseGene.of(0, 1, -6)));
  }

  /** Remembers whether it started above or below 0. */
  static Genome memory() {
    return Genome.of(
        Transfer.TANH, List.of(NeuronGene.of(NeuronType.OUTPUT), NeuronGene.of(NeuronType.HIDDEN)),
        List.of(SynapseGene.of(0, 0, 2), SynapseGene.of(1, 0, 0.5)));
  }

  /** Like an evolved controller for the pole: from the sensors directly to the motor. */
  static Genome controller() {
    var input = NeuronGene.of(NeuronType.INPUT);
    return Genome.of(
        Transfer.TANH, List.of(input, input, input, input, NeuronGene.of(NeuronType.OUTPUT)),
        List.of(SynapseGene.of(0, 4, 0.4), SynapseGene.of(1, 4, 9), SynapseGene.of(3, 4, 1.7)));
  }

  static Genome random(int inputs, int outputs, int hidden, int synapses, double strength, long seed) {
    var random = new Random(seed);
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < inputs + outputs + hidden; i++) {
      NeuronType type = i < inputs ? NeuronType.INPUT : i < inputs + outputs ? NeuronType.OUTPUT : NeuronType.HIDDEN;
      neurons.add(NeuronGene.of(type).withBias(type == NeuronType.INPUT ? 0 : random.nextGaussian()));
    }
    var connections = new ArrayList<SynapseGene>();
    for (int i = 0; i < synapses; i++) {
      connections.add(
          SynapseGene.of(
              random.nextInt(neurons.size()), inputs + random.nextInt(outputs + hidden), strength * random.nextGaussian()));
    }
    return Genome.of(Transfer.TANH, neurons, connections);
  }
}
