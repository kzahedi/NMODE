package nmode.brightwell;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.SynapseMode;
import java.util.List;
import java.util.stream.Collectors;

/** Something about a network that a calculation varies. Neurons and synapses are counted from 0, as in the genome. */
public sealed interface Parameter {
  /** For the axis of a plot and the header of a CSV file. */
  String name();

  void apply(Network network, double value);

  /** Reports a parameter that this network does not have, before the calculation starts. */
  void check(Genome genome);

  /** The bias of a neuron. With a learning rule that changes the bias, this is only its start value. */
  record Bias(int neuron) implements Parameter {
    @Override
    public String name() {
      return "bias of neuron " + neuron;
    }

    @Override
    public void apply(Network network, double value) {
      network.setBias(neuron, value);
      // The output of inputs and read buffers contains the bias.
      network.setActivation(neuron, network.activation(neuron));
    }

    @Override
    public void check(Genome genome) {
      checkNeuron(genome, neuron);
    }
  }

  /** The weight of a synapse. Only for conventional synapses, because dynamic ones have no weight of their own. */
  record Weight(int synapse) implements Parameter {
    @Override
    public String name() {
      return "weight of synapse " + synapse;
    }

    @Override
    public void apply(Network network, double value) {
      network.setWeight(synapse, value);
    }

    @Override
    public void check(Genome genome) {
      if (synapse < 0 || synapse >= genome.synapses().size()) {
        throw new IllegalArgumentException("There is no synapse " + synapse);
      }
      if (genome.synapseMode() == SynapseMode.DYNAMIC) {
        throw new IllegalArgumentException("Dynamic synapses have no weight that could be varied");
      }
    }
  }

  /** The activation of a neuron. For an input neuron this is the input value, for all others the starting point. */
  record Activation(int neuron) implements Parameter {
    @Override
    public String name() {
      return "activation of neuron " + neuron;
    }

    @Override
    public void apply(Network network, double value) {
      network.setActivation(neuron, value);
    }

    @Override
    public void check(Genome genome) {
      checkNeuron(genome, neuron);
    }
  }

  /** Several parameters that always have the same value, for example two weights that should stay equal. */
  record Together(List<Parameter> parameters) implements Parameter {
    public Together {
      parameters = List.copyOf(parameters);
    }

    @Override
    public String name() {
      return parameters.stream().map(Parameter::name).collect(Collectors.joining(" and "));
    }

    @Override
    public void apply(Network network, double value) {
      for (Parameter p : parameters) {
        p.apply(network, value);
      }
    }

    @Override
    public void check(Genome genome) {
      for (Parameter p : parameters) {
        p.check(genome);
      }
    }
  }

  private static void checkNeuron(Genome genome, int neuron) {
    if (neuron < 0 || neuron >= genome.neurons().size()) {
      throw new IllegalArgumentException("There is no neuron " + neuron);
    }
  }
}
