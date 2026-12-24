package nmode.wallingford;

import static nmode.donnington.Parameter.number;
import static nmode.donnington.Parameter.onOff;
import static nmode.donnington.Parameter.whole;

import nmode.donnington.Parameter;
import nmode.donnington.Task;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All settings of the evolution, in groups. The standard values are those of the original ISEE, except that
 * more than one of the best stay, so that the evolution does not settle on one solution too early.
 */
public final class EvolutionSettings {
  public static final String SELECTION = "Selection";
  public static final String DIVERSITY = "Diversity";
  public static final String MUTATION = "Mutation";
  public static final String MODULES = "Modules";
  public static final String COSTS = "Costs";
  public static final String EVALUATION = "Evaluation";
  public static final String LEARNING = "Learning rule";

  static final List<String> RULE_PARAMETERS = List.of("alpha", "beta", "gamma", "delta");
  private static final double[] RULE_STARTS = {1, 0.01, 0.01, 0.02};

  private static final Map<String, List<Parameter>> GROUPS = groups();
  private static final List<Parameter> ALL = GROUPS.values().stream().flatMap(List::stream).toList();

  private EvolutionSettings() {}

  /** The parameters by group, in the order in which to show them. */
  public static Map<String, List<Parameter>> byGroup() {
    return GROUPS;
  }

  public static Values standard() {
    return of(Map.of());
  }

  /** Standard values except for the given ones. */
  public static Values of(Map<String, String> given) {
    return new Values(ALL, given);
  }

  /** Those that fit the task, except for the given ones. */
  public static Values of(Task task, Map<String, String> given) {
    var all = new LinkedHashMap<String, String>(task.evolution());
    all.putAll(given);
    return of(all);
  }

  private static Map<String, List<Parameter>> groups() {
    var groups = new LinkedHashMap<String, List<Parameter>>();
    groups.put(
        SELECTION,
        List.of(
            whole("populationSize", "New individuals per generation, on average", 1, 1_000_000, 50),
            number("selectionStrength", "0: everyone has equally many offspring. High: only the best", 0, 100, 0.55),
            whole("keepBest", "This many of the best always stay", 0, 1_000_000, 3)));
    groups.put(
        DIVERSITY,
        List.of(
            whole("ways", "Keeps the best of each kind of behaviour: this many classes for each of the first two measures. 0: off", 0, 50, 0),
            whole("youth", "For this many generations a new line competes only with other new ones. 0: off", 0, 1_000_000, 0),
            whole("newcomers", "Per generation, additional children of the very first network, each a new line", 0, 1_000_000, 0)));
    groups.put(
        MUTATION,
        List.of(
            number("weightProbability", "How often a weight changes", 0, 1, 0.3),
            number("weightStep", "How far a weight moves, and how large new weights are", 0, 100, 0.2),
            number("weightLimit", "No weight moves beyond this", 0, 1000, 20),
            number("biasProbability", "How often a bias changes", 0, 1, 0.1),
            number("biasStep", "How far a bias moves", 0, 100, 0.3),
            number("biasLimit", "No bias moves beyond this", 0, 1000, 10),
            number("kappaProbability", "How often the decay of a neuron changes", 0, 1, 0),
            number("kappaStep", "How far a decay moves", 0, 1, 0.1),
            number("kappaLimit", "No decay moves beyond this. From 1 on, activations can grow forever", 0, 10, 0.9),
            number("newSynapse", "Chance for each pair of neurons without a synapse", 0, 1, 0.3),
            number("lostSynapse", "Chance for each synapse", 0, 1, 0.6),
            number("newNeuron", "Chance for a new one, once for each neuron", 0, 1, 0.2),
            number("lostNeuron", "Chance for each hidden neuron", 0, 1, 0.4),
            number("connectivity", "How likely a new neuron is connected to each other one, per direction", 0, 1, 0.5),
            whole("maxHidden", "No new neurons from this number of hidden ones on", 0, 100_000, 100),
            onOff("balanced", "New synapses count per existing synapse, as lost ones do, so networks grow less", false),
            onOff("dale", "Dale's rule: all dynamic synapses from a neuron have the same sign", false)));
    groups.put(
        MODULES,
        List.of(
            number("stepChange", "How much the step size of a design differs from that of its parent. 0: never", 0, 2, 0.2),
            number("splitDesign", "Chance that a design with several places becomes two", 0, 1, 0.03),
            number("mergeDesigns", "Chance that two designs with the same sensors and motors become one", 0, 1, 0.01),
            number("changeConnections", "Chance for a new or a lost connection between two modules", 0, 1, 0.03),
            number("crossover", "How many children have two parents", 0, 1, 0.2)));
    groups.put(
        COSTS,
        List.of(
            number("neuronCost", "Taken off the fitness for each hidden neuron", 0, 1e6, 2.5),
            number("synapseCost", "Taken off the fitness for each synapse", 0, 1e6, 4.5)));
    groups.put(
        EVALUATION,
        List.of(
            whole("trials", "Each network starts this many times. The fitness is the average", 1, 10_000, 1),
            number("worstWeight", "How much the worst start counts instead of the average", 0, 1, 0),
            onOff("screening", "After the first start only the better half gets the other ones", false),
            onOff("sameStarts", "Everyone in a generation gets the same starts, so luck counts less", true),
            onOff("randomActivity", "Networks start with random activity instead of silence", true),
            onOff("legacy", "Keeps four mistakes of the original program, only for comparisons", false)));
    var learning = new ArrayList<Parameter>();
    for (int i = 0; i < RULE_PARAMETERS.size(); i++) {
      String name = RULE_PARAMETERS.get(i);
      learning.add(number(name + "Start", "Value of " + name + " in the first networks", -1e6, 1e6, RULE_STARTS[i]));
      learning.add(number(name + "Probability", "How often " + name + " changes", 0, 1, 0));
      learning.add(number(name + "Step", "How far " + name + " moves", 0, 1e6, 0.01));
      learning.add(number(name + "Min", "Smallest value of " + name, -1e6, 1e6, 0));
      learning.add(number(name + "Max", "Largest value of " + name, -1e6, 1e6, 1));
    }
    groups.put(LEARNING, List.copyOf(learning));
    return groups;
  }
}
