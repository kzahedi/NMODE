package nmode.cholsey;

/** What a neuron is for. */
public enum NeuronType {
  /** Takes a value from outside. Its output is that value plus the bias, in the same step. */
  INPUT,
  /** Its output leaves the network. */
  OUTPUT,
  /** Passes its activation on without a transfer function. The output is the activation plus the bias once more. */
  READ_BUFFER,
  HIDDEN
}
