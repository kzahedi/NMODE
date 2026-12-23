package nmode.cholsey;

/**
 * Changes a network while it runs. Called once per step for every output and hidden neuron of a network with dynamic
 * synapses, after all activations and before all outputs are computed.
 *
 * <p>To add a rule, implement this interface and name the class as a provider of it, in {@code module-info.java} or in
 * {@code META-INF/services/nmode.cholsey.LearningRule}. A rule is used by many networks at the same time, so it must not
 * keep anything between two calls.
 */
public interface LearningRule {
  /** The name that genomes and files use. */
  String name();

  /** Changes bias, transmitter and receptor of the neuron. The new values count from the next step on. */
  void update(Learning neuron);
}
