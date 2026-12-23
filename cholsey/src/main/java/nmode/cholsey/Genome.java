package nmode.cholsey;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Structure and weights of a network. It never changes; evolution and the editor make new ones. To run it, make a
 * {@link Network}.
 *
 * <p>The order of the neurons gives them their index. The order of the synapses into the same neuron is the order in
 * which they are added up, which matters for the last digits.
 *
 * @param learningRule name of the rule that changes the levels, or null
 * @param properties numbers that a learning rule or an old file attaches to the whole network
 */
public record Genome(
    Transfer transfer,
    SynapseMode synapseMode,
    String learningRule,
    List<Double> properties,
    List<NeuronGene> neurons,
    List<SynapseGene> synapses) {

  public Genome {
    Objects.requireNonNull(transfer, "transfer");
    Objects.requireNonNull(synapseMode, "synapseMode");
    properties = List.copyOf(properties);
    properties.forEach(p -> requireFinite(p, "a property"));
    neurons = List.copyOf(neurons);
    synapses = List.copyOf(synapses);
    for (int i = 0; i < synapses.size(); i++) {
      SynapseGene s = synapses.get(i);
      if (s.source() < 0 || s.source() >= neurons.size() || s.target() < 0 || s.target() >= neurons.size()) {
        throw new IllegalArgumentException(
            "Synapse %d connects neuron %d to neuron %d, but there are only %d neurons, counted from 0"
                .formatted(i, s.source(), s.target(), neurons.size()));
      }
    }
  }

  /** A network with fixed weights and no learning rule. */
  public static Genome of(Transfer transfer, List<NeuronGene> neurons, List<SynapseGene> synapses) {
    return new Genome(transfer, SynapseMode.CONVENTIONAL, null, List.of(), neurons, synapses);
  }

  /** The indices of all neurons of this type, in order. */
  public int[] indices(NeuronType type) {
    int[] found = new int[count(type)];
    int next = 0;
    for (int i = 0; i < neurons.size(); i++) {
      if (neurons.get(i).type() == type) {
        found[next++] = i;
      }
    }
    return found;
  }

  public int count(NeuronType type) {
    int count = 0;
    for (NeuronGene n : neurons) {
      if (n.type() == type) {
        count++;
      }
    }
    return count;
  }

  /** The weight of a synapse before the first step. */
  public double weight(SynapseGene s) {
    return switch (synapseMode) {
      case CONVENTIONAL -> s.strength();
      case DYNAMIC ->
          neurons.get(s.source()).effectiveTransmitter()
              * neurons.get(s.target()).effectiveReceptor()
              * s.type().sign();
    };
  }

  /** The same genome with other neurons and synapses. */
  public Genome with(List<NeuronGene> newNeurons, List<SynapseGene> newSynapses) {
    return new Genome(transfer, synapseMode, learningRule, properties, newNeurons, newSynapses);
  }

  public Genome withNeuron(int index, NeuronGene neuron) {
    var changed = new ArrayList<>(neurons);
    changed.set(index, neuron);
    return with(changed, synapses);
  }

  public Genome withSynapse(int index, SynapseGene synapse) {
    var changed = new ArrayList<>(synapses);
    changed.set(index, synapse);
    return with(neurons, changed);
  }

  public Genome withLearningRule(String name) {
    return new Genome(transfer, synapseMode, name, properties, neurons, synapses);
  }

  static void requireFinite(double value, String name) {
    if (!Double.isFinite(value)) {
      throw new IllegalArgumentException(name + " must be a number, not " + value);
    }
  }
}
