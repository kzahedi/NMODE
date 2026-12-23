package nmode.cholsey;

import java.util.Objects;

/**
 * One synapse of a {@link Genome}.
 *
 * @param source index of the neuron it comes from
 * @param target index of the neuron it goes to
 * @param strength the weight, only for conventional synapses
 * @param type the sign, only for dynamic synapses
 */
public record SynapseGene(int source, int target, double strength, SynapseType type, ProcessMode process) {

  public SynapseGene {
    Genome.requireFinite(strength, "strength");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(process, "process");
  }

  public static SynapseGene of(int source, int target, double strength) {
    return new SynapseGene(source, target, strength, SynapseType.INHIBITORY, ProcessMode.DYNAMIC);
  }

  public SynapseGene withStrength(double value) {
    return new SynapseGene(source, target, value, type, process);
  }

  public SynapseGene withType(SynapseType value) {
    return new SynapseGene(source, target, strength, value, process);
  }

  public SynapseGene withProcess(ProcessMode value) {
    return new SynapseGene(source, target, strength, type, value);
  }
}
