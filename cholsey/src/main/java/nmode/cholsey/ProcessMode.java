package nmode.cholsey;

/** What evolution may do with a neuron or synapse. */
public enum ProcessMode {
  /** Everything. */
  DYNAMIC,
  /** Change its values, but not remove it. */
  CONSISTENT,
  /** Nothing. */
  STATIC
}
