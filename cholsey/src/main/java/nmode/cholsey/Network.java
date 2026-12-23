package nmode.cholsey;

import java.util.List;

/**
 * A running network. One step:
 *
 * <ol>
 *   <li>The inputs are set. Their output changes at once.
 *   <li>All other neurons, at the same time: activation = kappa * activation + bias + sum(weight * output of source).
 *   <li>With dynamic synapses, the learning rule changes bias and levels.
 *   <li>All other neurons: output = transfer(activation), for read buffers activation + bias.
 * </ol>
 *
 * <p>The order of all additions is that of the original ISEE, so results are the same to the last digit. Synapses into
 * input neurons have no effect. Not safe for use by several threads.
 */
public final class Network {
  private final Genome genome;
  private final LearningRule rule;
  private final Transfer transfer;
  private final boolean dynamic;

  private final int size;
  private final int[] inputs;
  private final int[] outputs;
  private final NeuronType[] type;
  private final double[] kappa;
  private final double[] activation;
  private final double[] output;
  private final double[] bias;
  private final double[] transmitter;
  private final double[] receptor;

  // The synapses into neuron i are those from first[i] to first[i + 1].
  private final int[] first;
  private final int[] source;
  private final int[] gene;
  private final double[] strength;

  private final Learning learning = new Learning();

  /** Uses the learning rule that the genome names, if it names one. */
  public Network(Genome genome) {
    this(genome, genome.learningRule() == null ? null : LearningRules.named(genome.learningRule()));
  }

  /** Uses this rule, or none if it is null, whatever the genome says. */
  public Network(Genome genome, LearningRule rule) {
    this.genome = genome;
    this.rule = rule;
    transfer = genome.transfer();
    dynamic = genome.synapseMode() == SynapseMode.DYNAMIC;
    size = genome.neurons().size();
    inputs = genome.indices(NeuronType.INPUT);
    outputs = genome.indices(NeuronType.OUTPUT);
    type = new NeuronType[size];
    kappa = new double[size];
    activation = new double[size];
    output = new double[size];
    bias = new double[size];
    transmitter = new double[size];
    receptor = new double[size];

    List<SynapseGene> synapses = genome.synapses();
    first = new int[size + 1];
    for (SynapseGene s : synapses) {
      first[s.target() + 1]++;
    }
    for (int i = 0; i < size; i++) {
      first[i + 1] += first[i];
    }
    source = new int[synapses.size()];
    gene = new int[synapses.size()];
    strength = new double[synapses.size()];
    int[] next = first.clone();
    for (int i = 0; i < synapses.size(); i++) {
      SynapseGene s = synapses.get(i);
      int place = next[s.target()]++;
      source[place] = s.source();
      gene[place] = i;
      strength[place] = dynamic ? s.type().sign() : s.strength();
    }
    reset();
  }

  /** Back to the start: activations and outputs 0, bias, kappa and levels as in the genome. Changed weights stay. */
  public void reset() {
    for (int i = 0; i < size; i++) {
      NeuronGene n = genome.neurons().get(i);
      type[i] = n.type();
      kappa[i] = n.kappa();
      bias[i] = n.bias();
      transmitter[i] = n.effectiveTransmitter();
      receptor[i] = n.effectiveReceptor();
      activation[i] = 0;
      output[i] = 0;
    }
  }

  /** Sets all inputs, makes one step and writes the values of the output neurons to {@code out}. */
  public void step(double[] in, double[] out) {
    if (in.length != inputs.length || out.length != outputs.length) {
      throw new IllegalArgumentException(
          "The network has %d inputs and %d outputs, not %d and %d"
              .formatted(inputs.length, outputs.length, in.length, out.length));
    }
    for (int i = 0; i < in.length; i++) {
      setInput(i, in[i]);
    }
    step();
    for (int i = 0; i < out.length; i++) {
      out[i] = output[outputs[i]];
    }
  }

  /** One step with the inputs as they are. */
  public void step() {
    for (int i = 0; i < size; i++) {
      if (type[i] == NeuronType.INPUT) {
        continue;
      }
      double sum = kappa[i] * activation[i] + bias[i];
      if (dynamic) {
        for (int s = first[i]; s < first[i + 1]; s++) {
          sum += transmitter[source[s]] * receptor[i] * strength[s] * output[source[s]];
        }
      } else {
        for (int s = first[i]; s < first[i + 1]; s++) {
          sum += strength[s] * output[source[s]];
        }
      }
      activation[i] = sum;
    }
    if (dynamic && rule != null) {
      learn();
    }
    for (int i = 0; i < size; i++) {
      updateOutput(i);
    }
  }

  private void learn() {
    for (int i = 0; i < size; i++) {
      if (type[i] == NeuronType.INPUT || type[i] == NeuronType.READ_BUFFER) {
        continue;
      }
      learning.output = output[i];
      learning.parameters = genome.neurons().get(i).parameters();
      learning.bias = bias[i];
      learning.transmitter = transmitter[i];
      learning.receptor = receptor[i];
      rule.update(learning);
      bias[i] = learning.bias;
      transmitter[i] = learning.transmitter;
      receptor[i] = learning.receptor;
    }
  }

  private void updateOutput(int i) {
    output[i] =
        type[i] == NeuronType.INPUT || type[i] == NeuronType.READ_BUFFER
            ? activation[i] + bias[i]
            : transfer.apply(activation[i]);
  }

  public Genome genome() {
    return genome;
  }

  public int size() {
    return size;
  }

  public int inputs() {
    return inputs.length;
  }

  public int outputs() {
    return outputs.length;
  }

  /** Sets the value of the input with this number, counted among the inputs. */
  public void setInput(int number, double value) {
    setActivation(inputs[number], value);
  }

  /** The value of the output with this number, counted among the outputs. */
  public double getOutput(int number) {
    return output[outputs[number]];
  }

  public double activation(int neuron) {
    return activation[neuron];
  }

  /** Sets the activation and computes the output that belongs to it. */
  public void setActivation(int neuron, double value) {
    activation[neuron] = value;
    updateOutput(neuron);
  }

  public double output(int neuron) {
    return output[neuron];
  }

  /** Sets only the output, for starting from a recorded state. */
  public void setOutput(int neuron, double value) {
    output[neuron] = value;
  }

  public double bias(int neuron) {
    return bias[neuron];
  }

  public void setBias(int neuron, double value) {
    bias[neuron] = value;
  }

  public double kappa(int neuron) {
    return kappa[neuron];
  }

  /** Changes how much of its activation a neuron keeps, while the network runs. The genome stays the same. */
  public void setKappa(int neuron, double value) {
    kappa[neuron] = value;
  }

  public double transmitter(int neuron) {
    return transmitter[neuron];
  }

  public double receptor(int neuron) {
    return receptor[neuron];
  }

  /** Sets the levels of an output or hidden neuron. */
  public void setLevels(int neuron, double newTransmitter, double newReceptor) {
    if (type[neuron] == NeuronType.INPUT || type[neuron] == NeuronType.READ_BUFFER) {
      throw new IllegalArgumentException("Neuron " + neuron + " has fixed levels");
    }
    transmitter[neuron] = newTransmitter;
    receptor[neuron] = newReceptor;
  }

  /** The present weight of a synapse of the genome. */
  public double weight(int synapse) {
    int place = place(synapse);
    int target = genome.synapses().get(synapse).target();
    return dynamic ? transmitter[source[place]] * receptor[target] * strength[place] : strength[place];
  }

  /** Changes a weight while the network runs. The genome stays the same. */
  public void setWeight(int synapse, double value) {
    if (dynamic) {
      throw new IllegalStateException("Dynamic synapses have no weight of their own");
    }
    strength[place(synapse)] = value;
  }

  private int place(int synapse) {
    for (int s = 0; s < gene.length; s++) {
      if (gene[s] == synapse) {
        return s;
      }
    }
    throw new IndexOutOfBoundsException("No synapse " + synapse);
  }
}
