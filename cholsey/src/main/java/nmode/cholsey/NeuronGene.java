package nmode.cholsey;

import java.util.Objects;

/**
 * One neuron of a {@link Genome}.
 *
 * @param kappa how much of its activation the neuron keeps from one step to the next
 * @param transmitter start value, only for dynamic synapses
 * @param receptor start value, only for dynamic synapses
 */
public record NeuronGene(
    NeuronType type,
    double bias,
    double kappa,
    double transmitter,
    double receptor,
    RuleParameters parameters,
    ProcessMode process,
    DaleMode dale) {

  public NeuronGene {
    Objects.requireNonNull(type, "type");
    Genome.requireFinite(bias, "bias");
    Genome.requireFinite(kappa, "kappa");
    Genome.requireFinite(transmitter, "transmitter");
    Genome.requireFinite(receptor, "receptor");
    Objects.requireNonNull(parameters, "parameters");
    Objects.requireNonNull(process, "process");
    Objects.requireNonNull(dale, "dale");
  }

  /** A neuron with everything at its default. */
  public static NeuronGene of(NeuronType type) {
    return new NeuronGene(type, 0, 0, 0, 0, RuleParameters.DEFAULT, ProcessMode.DYNAMIC, DaleMode.UNDEFINED);
  }

  public NeuronGene withBias(double value) {
    return new NeuronGene(type, value, kappa, transmitter, receptor, parameters, process, dale);
  }

  public NeuronGene withKappa(double value) {
    return new NeuronGene(type, bias, value, transmitter, receptor, parameters, process, dale);
  }

  public NeuronGene withLevels(double newTransmitter, double newReceptor) {
    return new NeuronGene(type, bias, kappa, newTransmitter, newReceptor, parameters, process, dale);
  }

  public NeuronGene withParameters(RuleParameters value) {
    return new NeuronGene(type, bias, kappa, transmitter, receptor, value, process, dale);
  }

  public NeuronGene withProcess(ProcessMode value) {
    return new NeuronGene(type, bias, kappa, transmitter, receptor, parameters, value, dale);
  }

  public NeuronGene withDale(DaleMode value) {
    return new NeuronGene(type, bias, kappa, transmitter, receptor, parameters, process, value);
  }

  /** The transmitter level that counts: fixed for inputs and read buffers. */
  public double effectiveTransmitter() {
    return switch (type) {
      case INPUT -> 1;
      case READ_BUFFER -> 0;
      case OUTPUT, HIDDEN -> transmitter;
    };
  }

  /** The receptor level that counts: fixed for inputs and read buffers. */
  public double effectiveReceptor() {
    return switch (type) {
      case INPUT -> 0;
      case READ_BUFFER -> 1;
      case OUTPUT, HIDDEN -> receptor;
    };
  }
}
