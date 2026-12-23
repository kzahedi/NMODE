package nmode.windsor;

import nmode.brightwell.Parameter;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Something about a network that a calculation can vary.
 *
 * @param index of the neuron or synapse in the genome
 */
record Variable(Kind kind, int index) {
  enum Kind {
    BIAS,
    WEIGHT,
    INPUT,
    START;

    /** Whether it is part of the network. The others are given from outside. */
    boolean inNetwork() {
      return this == BIAS || this == WEIGHT;
    }
  }

  Parameter parameter() {
    return switch (kind) {
      case BIAS -> new Parameter.Bias(index);
      case WEIGHT -> new Parameter.Weight(index);
      case INPUT, START -> new Parameter.Activation(index);
    };
  }

  /** What it is now, 0 for what is not in the network. */
  double value(Genome genome) {
    return switch (kind) {
      case BIAS -> genome.neurons().get(index).bias();
      case WEIGHT -> genome.synapses().get(index).strength();
      case INPUT, START -> 0;
    };
  }

  Genome in(Genome genome, double value) {
    return switch (kind) {
      case BIAS -> genome.withNeuron(index, genome.neurons().get(index).withBias(value));
      case WEIGHT -> genome.withSynapse(index, genome.synapses().get(index).withStrength(value));
      case INPUT, START -> throw new IllegalArgumentException("A network has no " + kind);
    };
  }

  /** @param names of the neurons */
  String name(Genome genome, String[] names) {
    return switch (kind) {
      case BIAS -> "Bias of " + names[index];
      case INPUT -> "Input " + (names[index].startsWith("Input ") ? names[index].substring(6) : names[index]);
      case START -> "Start of " + names[index];
      case WEIGHT -> {
        SynapseGene s = genome.synapses().get(index);
        List<SynapseGene> same =
            genome.synapses().subList(0, index).stream()
                .filter(o -> o.source() == s.source() && o.target() == s.target())
                .toList();
        yield "Weight from " + names[s.source()] + " to " + (s.source() == s.target() ? "itself" : names[s.target()])
            + (same.isEmpty() ? "" : " (" + (same.size() + 1) + ")");
      }
    };
  }

  /** Everything of these kinds, in the order of the kinds. */
  static List<Variable> all(Genome genome, List<Kind> kinds) {
    var all = new ArrayList<Variable>();
    for (Kind kind : kinds) {
      switch (kind) {
        case WEIGHT -> {
          for (int i = 0; i < genome.synapses().size() && genome.synapseMode() == SynapseMode.CONVENTIONAL; i++) {
            all.add(new Variable(kind, i));
          }
        }
        case BIAS, INPUT, START -> {
          for (int i = 0; i < genome.neurons().size(); i++) {
            // The bias of an input only shifts the input.
            if ((genome.neurons().get(i).type() == NeuronType.INPUT) == (kind == Kind.INPUT)) {
              all.add(new Variable(kind, i));
            }
          }
        }
      }
    }
    return all;
  }
}
