package nmode.reading;

import nmode.cholsey.DaleMode;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.ProcessMode;
import nmode.cholsey.RuleParameters;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.SynapseType;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Random genomes that use everything a genome can have, with neurons in any order and several synapses per pair. */
final class Genomes {
  private Genomes() {}

  static Genome random(Random random) {
    var neurons = new ArrayList<NeuronGene>();
    int size = 1 + random.nextInt(12);
    for (int i = 0; i < size; i++) {
      neurons.add(
          new NeuronGene(
              any(random, NeuronType.values()),
              random.nextGaussian(),
              1.8 * random.nextDouble() - 0.9,
              2 * random.nextGaussian(),
              2 * random.nextGaussian(),
              new RuleParameters(
                  random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian(),
                  random.nextGaussian(), random.nextGaussian()),
              any(random, ProcessMode.values()),
              any(random, DaleMode.values())));
    }
    var synapses = new ArrayList<SynapseGene>();
    for (int i = random.nextInt(4 * size); i > 0; i--) {
      synapses.add(
          new SynapseGene(
              random.nextInt(size),
              random.nextInt(size),
              3 * random.nextGaussian(),
              any(random, SynapseType.values()),
              any(random, ProcessMode.values())));
    }
    List<Double> properties = random.doubles(random.nextInt(4)).boxed().toList();
    return new Genome(
        any(random, Transfer.values()), any(random, SynapseMode.values()), random.nextBoolean() ? "a rule" : null,
        properties, neurons, synapses);
  }

  private static <E> E any(Random random, E[] values) {
    return values[random.nextInt(values.length)];
  }
}
