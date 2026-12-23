package nmode.wallingford;

import nmode.cholsey.DaleMode;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.ProcessMode;
import nmode.cholsey.RuleParameters;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.SynapseType;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;

/**
 * Makes a changed copy of a genome: first the values, then new synapses, new neurons, lost synapses, lost neurons, as in
 * the original ISEE. In networks with dynamic synapses the sign of a synapse changes instead of its weight, and the
 * parameters of the learning rule are the same in all neurons.
 */
public final class Mutation {
  private final double weightProbability;
  private final double weightStep;
  private final double weightLimit;
  private final double biasProbability;
  private final double biasStep;
  private final double biasLimit;
  private final double kappaProbability;
  private final double kappaStep;
  private final double kappaLimit;
  private final double newSynapse;
  private final double lostSynapse;
  private final double newNeuron;
  private final double lostNeuron;
  private final double connectivity;
  private final int maxHidden;
  private final boolean dale;
  private final boolean balanced;
  private final boolean legacy;
  private final RuleParameters ruleStart;
  private final RuleChange[] ruleChanges = new RuleChange[EvolutionSettings.RULE_PARAMETERS.size()];

  private record RuleChange(double probability, double step, double min, double max) {}

  public Mutation(Values settings) {
    weightProbability = settings.number("weightProbability");
    weightStep = settings.number("weightStep");
    weightLimit = settings.number("weightLimit");
    biasProbability = settings.number("biasProbability");
    biasStep = settings.number("biasStep");
    biasLimit = settings.number("biasLimit");
    kappaProbability = settings.number("kappaProbability");
    kappaStep = settings.number("kappaStep");
    kappaLimit = settings.number("kappaLimit");
    newSynapse = settings.number("newSynapse");
    lostSynapse = settings.number("lostSynapse");
    newNeuron = settings.number("newNeuron");
    lostNeuron = settings.number("lostNeuron");
    connectivity = settings.number("connectivity");
    maxHidden = settings.whole("maxHidden");
    dale = settings.on("dale");
    balanced = settings.on("balanced");
    legacy = settings.on("legacy");
    ruleStart = ruleStart(settings);
    for (int i = 0; i < ruleChanges.length; i++) {
      String name = EvolutionSettings.RULE_PARAMETERS.get(i);
      ruleChanges[i] =
          new RuleChange(
              settings.number(name + "Probability"),
              settings.number(name + "Step"),
              settings.number(name + "Min"),
              settings.number(name + "Max"));
    }
  }

  double weightStep() {
    return weightStep;
  }

  /** The parameters of the learning rule in the first networks. */
  static RuleParameters ruleStart(Values settings) {
    return new RuleParameters(
        settings.number("alphaStart"),
        settings.number("betaStart"),
        settings.number("gammaStart"),
        settings.number("deltaStart"),
        RuleParameters.DEFAULT.my(),
        RuleParameters.DEFAULT.ny());
  }

  public Genome mutate(Genome parent, RandomGenerator random) {
    return mutate(parent, random, neuron -> true, neuron -> true, 1);
  }

  /**
   * For a part of a network, where some neurons are only for signals from or to other parts.
   *
   * @param sends whether a new synapse may come from the neuron with this index
   * @param receives whether a new synapse may go to it
   * @param scale makes all steps of weights and biases larger or smaller
   */
  Genome mutate(
      Genome parent, RandomGenerator random, IntPredicate sends, IntPredicate receives, double scale) {
    return new Draft(parent, random, sends, receives, scale).mutate();
  }

  /** Changes a single weight, as those of all synapses. */
  double changeWeight(double weight, RandomGenerator random, double scale) {
    return happens(weightProbability, random) ? move(weight, scale * weightStep, weightLimit, false, random) : weight;
  }

  private static boolean happens(double probability, RandomGenerator random) {
    return probability > 0 && random.nextDouble() <= probability;
  }

  /**
   * Moves a value by a random step. If that would pass the limit, it goes the same way towards 0.
   *
   * @param jump bug 14: near the negative limit, the original jumps to the positive one
   */
  private static double move(double value, double size, double limit, boolean jump, RandomGenerator random) {
    double step = size * random.nextGaussian();
    if (Math.abs(value + step) < limit) {
      return value + step;
    }
    if (value < 0) {
      return jump ? Math.max(value + Math.abs(step), limit) : Math.min(value + Math.abs(step), limit);
    }
    if (value > 0) {
      return Math.max(value - Math.abs(step), -limit);
    }
    return value;
  }

  /** One genome in the making. */
  private final class Draft {
    private final Genome parent;
    private final RandomGenerator random;
    private final IntPredicate sends;
    private final IntPredicate receives;
    private final double scale;
    private final boolean dynamic;
    private final List<NeuronGene> neurons;
    private final List<SynapseGene> synapses;

    Draft(Genome parent, RandomGenerator random, IntPredicate sends, IntPredicate receives, double scale) {
      this.parent = parent;
      this.random = random;
      this.sends = sends;
      this.receives = receives;
      this.scale = scale;
      dynamic = parent.synapseMode() == SynapseMode.DYNAMIC;
      neurons = new ArrayList<>(parent.neurons());
      synapses = new ArrayList<>(parent.synapses());
    }

    Genome mutate() {
      changeSynapses();
      changeNeurons(biasProbability, n -> n.withBias(move(n.bias(), scale * biasStep, biasLimit, legacy)));
      changeNeurons(kappaProbability, n -> n.withKappa(move(n.kappa(), kappaStep, kappaLimit, false)));
      addSynapses();
      addNeurons();
      loseSynapses();
      if (legacy && lostSynapse > 0) {
        loseIsolated();
      }
      loseNeurons();
      if (!legacy) {
        // Bug 13: the original cleans up only before neurons are lost, so isolated ones stay and cost fitness.
        loseIsolated();
      }
      changeRuleParameters();
      if (dynamic) {
        loseWithoutInput();
      }
      return parent.with(neurons, synapses);
    }

    private boolean happens(double probability) {
      return Mutation.happens(probability, random);
    }

    private double move(double value, double size, double limit, boolean jump) {
      return Mutation.move(value, size, limit, jump, random);
    }

    private void changeSynapses() {
      if (dynamic && dale) {
        changeSignsOfNeurons();
        return;
      }
      for (int i = 0; i < synapses.size(); i++) {
        SynapseGene s = synapses.get(i);
        if (s.process() != ProcessMode.STATIC && happens(weightProbability)) {
          synapses.set(
              i,
              dynamic
                  ? s.withType(opposite(s.type()))
                  : s.withStrength(move(s.strength(), scale * weightStep, weightLimit, false)));
        }
      }
    }

    /** With Dale's rule the sign belongs to the neuron, so all synapses from it change together. */
    private void changeSignsOfNeurons() {
      for (int i = 0; i < neurons.size(); i++) {
        NeuronGene n = neurons.get(i);
        if (n.dale() != DaleMode.UNDEFINED && n.process() != ProcessMode.STATIC && happens(weightProbability)) {
          SynapseType type = opposite(type(n.dale()));
          neurons.set(i, n.withDale(dale(type)));
          for (int s = 0; s < synapses.size(); s++) {
            if (synapses.get(s).source() == i) {
              synapses.set(s, synapses.get(s).withType(type));
            }
          }
        }
      }
    }

    private void changeNeurons(double probability, UnaryOperator<NeuronGene> change) {
      for (int i = 0; i < neurons.size(); i++) {
        NeuronGene n = neurons.get(i);
        if (n.process() != ProcessMode.STATIC && n.type() != NeuronType.INPUT && happens(probability)) {
          neurons.set(i, change.apply(n));
        }
      }
    }

    private boolean connected(int source, int target) {
      for (SynapseGene s : synapses) {
        if (s.source() == source && s.target() == target) {
          return true;
        }
      }
      return false;
    }

    private boolean canSend(int neuron) {
      NeuronGene n = neurons.get(neuron);
      return sends.test(neuron) && n.type() != NeuronType.READ_BUFFER && n.process() != ProcessMode.STATIC;
    }

    private boolean canReceive(int neuron) {
      NeuronGene n = neurons.get(neuron);
      return receives.test(neuron) && n.type() != NeuronType.INPUT && n.process() != ProcessMode.STATIC;
    }

    private void addSynapses() {
      if (newSynapse <= 0) {
        return;
      }
      double probability = balanced ? balancedProbability() : newSynapse;
      for (int source = 0; source < neurons.size(); source++) {
        for (int target = 0; target < neurons.size(); target++) {
          if (canSend(source)
              && canReceive(target)
              && !connected(source, target)
              && happens(probability)) {
            addSynapse(source, target);
          }
        }
      }
    }

    /** So that a network gets as many new synapses as it loses if both chances are equal, however large it is. */
    private double balancedProbability() {
      int free = 0;
      for (int source = 0; source < neurons.size(); source++) {
        for (int target = 0; target < neurons.size(); target++) {
          free += canSend(source) && canReceive(target) && !connected(source, target) ? 1 : 0;
        }
      }
      return free == 0 ? 0 : Math.min(1, newSynapse * Math.max(1, synapses.size()) / free);
    }

    private void addSynapse(int source, int target) {
      synapses.add(
          SynapseGene.of(source, target, scale * weightStep * random.nextGaussian()).withType(newType(source)));
    }

    /** Bug 9: in the original, all new dynamic synapses are inhibitory and Dale's rule does nothing. */
    private SynapseType newType(int source) {
      if (!dynamic) {
        return SynapseType.INHIBITORY; // Without a meaning.
      }
      NeuronGene n = neurons.get(source);
      if (dale && n.dale() != DaleMode.UNDEFINED) {
        return type(n.dale());
      }
      SynapseType type = random.nextBoolean() ? SynapseType.INHIBITORY : SynapseType.EXCITATORY;
      if (dale) {
        neurons.set(source, n.withDale(dale(type)));
      }
      return type;
    }

    private void addNeurons() {
      int before = neurons.size();
      int hidden = (int) neurons.stream().filter(n -> n.type() == NeuronType.HIDDEN).count();
      boolean connected = false;
      for (int i = 0; i < before && hidden < maxHidden; i++) {
        if (!happens(newNeuron)) {
          continue;
        }
        int added = neurons.size();
        neurons.add(NeuronGene.of(NeuronType.HIDDEN).withParameters(dynamic ? sharedParameters() : ruleStart));
        int synapsesBefore = synapses.size();
        for (int source = 0; source < before; source++) {
          if (happens(connectivity) && canSend(source)) {
            addSynapse(source, added);
          }
        }
        for (int target = 0; target < before; target++) {
          if (happens(connectivity) && canReceive(target)) {
            addSynapse(added, target);
          }
        }
        boolean isolated = synapses.size() == synapsesBefore;
        connected |= !isolated;
        // Bug 8: after one connected neuron, the original also keeps isolated ones.
        if (isolated && !(legacy && connected)) {
          neurons.removeLast();
        } else {
          hidden++;
        }
      }
    }

    private void loseSynapses() {
      synapses.removeIf(
          s ->
              s.process() == ProcessMode.DYNAMIC
                  && neurons.get(s.source()).process() != ProcessMode.STATIC
                  && neurons.get(s.target()).process() != ProcessMode.STATIC
                  && happens(lostSynapse));
    }

    private void loseNeurons() {
      for (int i = 0; i < neurons.size(); i++) {
        if (happens(lostNeuron) && canBeLost(neurons.get(i))) {
          remove(i--);
        }
      }
    }

    private boolean canBeLost(NeuronGene n) {
      return n.type() == NeuronType.HIDDEN && n.process() == ProcessMode.DYNAMIC;
    }

    /** Removes neurons with no synapse from or to another one. */
    private void loseIsolated() {
      for (int i = 0; i < neurons.size(); i++) {
        int index = i;
        if (canBeLost(neurons.get(i))
            && synapses.stream()
                .noneMatch(s -> s.source() != s.target() && (s.source() == index || s.target() == index))) {
          remove(i--);
        }
      }
    }

    /** Without input, a neuron with a learning rule does nothing useful. Removing one can leave another without. */
    private void loseWithoutInput() {
      boolean again = true;
      while (again) {
        again = false;
        for (int i = 0; i < neurons.size(); i++) {
          int index = i;
          if (canBeLost(neurons.get(i)) && synapses.stream().noneMatch(s -> s.target() == index)) {
            remove(i--);
            again = true;
          }
        }
      }
    }

    private void remove(int neuron) {
      neurons.remove(neuron);
      synapses.removeIf(s -> s.source() == neuron || s.target() == neuron);
      synapses.replaceAll(
          s ->
              s.source() < neuron && s.target() < neuron
                  ? s
                  : new SynapseGene(
                      s.source() > neuron ? s.source() - 1 : s.source(),
                      s.target() > neuron ? s.target() - 1 : s.target(),
                      s.strength(),
                      s.type(),
                      s.process()));
    }

    private void changeRuleParameters() {
      if (dynamic) {
        // Bug 16: in the original, this is one value for the whole program, so offspring do not inherit it.
        RuleParameters changed = change(sharedParameters());
        neurons.replaceAll(n -> n.withParameters(changed));
      } else {
        neurons.replaceAll(n -> n.type() == NeuronType.INPUT ? n : n.withParameters(change(n.parameters())));
      }
    }

    private RuleParameters sharedParameters() {
      return neurons.isEmpty() ? ruleStart : neurons.getFirst().parameters();
    }

    private RuleParameters change(RuleParameters p) {
      return new RuleParameters(
          change(p.alpha(), ruleChanges[0]),
          change(p.beta(), ruleChanges[1]),
          change(p.gamma(), ruleChanges[2]),
          change(p.delta(), ruleChanges[3]),
          p.my(),
          p.ny());
    }

    private double change(double value, RuleChange change) {
      return happens(change.probability())
          ? Math.min(change.max(), Math.max(change.min(), value + change.step() * random.nextGaussian()))
          : value;
    }
  }

  private static SynapseType opposite(SynapseType type) {
    return type == SynapseType.INHIBITORY ? SynapseType.EXCITATORY : SynapseType.INHIBITORY;
  }

  private static SynapseType type(DaleMode mode) {
    return mode == DaleMode.INHIBITORY ? SynapseType.INHIBITORY : SynapseType.EXCITATORY;
  }

  private static DaleMode dale(SynapseType type) {
    return type == SynapseType.INHIBITORY ? DaleMode.INHIBITORY : DaleMode.EXCITATORY;
  }
}
