package nmode.cholsey;

/** What a {@link LearningRule} sees of a neuron, and what it may change. Valid only during the call. */
public final class Learning {
  double output;
  RuleParameters parameters;

  public double bias;
  public double transmitter;
  public double receptor;

  Learning() {}

  /** The output of the neuron before this step. */
  public double output() {
    return output;
  }

  public RuleParameters parameters() {
    return parameters;
  }
}
