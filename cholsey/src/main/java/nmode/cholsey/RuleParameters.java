package nmode.cholsey;

/** The parameters of a neuron that a learning rule may use. What they mean is up to the rule. */
public record RuleParameters(double alpha, double beta, double gamma, double delta, double my, double ny) {
  public static final RuleParameters DEFAULT = new RuleParameters(1, 0.01, 0.01, 0.02, 0.015, 0.015);

  public RuleParameters {
    Genome.requireFinite(alpha, "alpha");
    Genome.requireFinite(beta, "beta");
    Genome.requireFinite(gamma, "gamma");
    Genome.requireFinite(delta, "delta");
    Genome.requireFinite(my, "my");
    Genome.requireFinite(ny, "ny");
  }
}
