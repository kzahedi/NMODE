package nmode.cholsey;

/**
 * The empty template of the original ISEE, needed for files that name it. It sets both levels to 0, so all dynamic
 * synapses have the weight 0 from the second step on.
 */
public final class EmptyRule implements LearningRule {
  /** Spelled as in the old files. */
  @Override
  public String name() {
    return "__Emtpy";
  }

  @Override
  public void update(Learning neuron) {
    neuron.transmitter = 0;
    neuron.receptor = 0;
  }
}
