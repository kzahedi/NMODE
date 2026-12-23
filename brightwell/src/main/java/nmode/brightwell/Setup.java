package nmode.brightwell;

import nmode.cholsey.Genome;
import nmode.cholsey.LearningRule;
import nmode.cholsey.LearningRules;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;

/**
 * A network and the state in which every calculation starts.
 *
 * @param start the activation of every neuron. For an input neuron this is its input value, which stays constant.
 */
public record Setup(Genome genome, List<Double> start) {

  public Setup {
    start = List.copyOf(start);
    if (start.size() != genome.neurons().size()) {
      throw new IllegalArgumentException(
          "%d start values for %d neurons".formatted(start.size(), genome.neurons().size()));
    }
  }

  /** All activations and inputs 0. */
  public static Setup of(Genome genome) {
    return new Setup(genome, Collections.nCopies(genome.neurons().size(), 0.0));
  }

  /** The same with these constant input values, one for each input neuron. */
  public Setup withInputs(double... values) {
    int[] inputs = genome.indices(NeuronType.INPUT);
    if (values.length != inputs.length) {
      throw new IllegalArgumentException("%d values for %d inputs".formatted(values.length, inputs.length));
    }
    var changed = new ArrayList<>(start);
    for (int i = 0; i < inputs.length; i++) {
      changed.set(inputs[i], values[i]);
    }
    return new Setup(genome, changed);
  }

  /** The same with another start activation of one neuron. */
  public Setup withStart(int neuron, double activation) {
    var changed = new ArrayList<>(start);
    changed.set(neuron, activation);
    return new Setup(genome, changed);
  }

  /** The same with random activations from -1 to 1, as in the original ISEE. The inputs stay. */
  public Setup withRandomStart(long seed) {
    // The first numbers of java.util.Random are almost the same for seeds 0, 1, 2 and so on.
    var random = new SplittableRandom(seed);
    var changed = new ArrayList<>(start);
    for (int i = 0; i < changed.size(); i++) {
      if (genome.neurons().get(i).type() != NeuronType.INPUT) {
        changed.set(i, 2 * random.nextDouble() - 1);
      }
    }
    return new Setup(genome, changed);
  }

  /** The rule is looked up only once, because that is slow compared to a short run. */
  LearningRule rule() {
    return genome.learningRule() == null ? null : LearningRules.named(genome.learningRule());
  }

  Network network(LearningRule rule) {
    var network = new Network(genome, rule);
    restart(network);
    return network;
  }

  /** Back to the start. A changed weight stays. */
  void restart(Network network) {
    network.reset();
    for (int i = 0; i < start.size(); i++) {
      network.setActivation(i, start.get(i));
    }
  }
}
