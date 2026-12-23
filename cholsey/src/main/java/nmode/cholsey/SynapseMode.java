package nmode.cholsey;

/** Where the weights of a network come from. */
public enum SynapseMode {
  /** Each synapse has its own fixed strength. */
  CONVENTIONAL,
  /** The weight is transmitter(source) * receptor(target), negative for inhibitory synapses. */
  DYNAMIC
}
