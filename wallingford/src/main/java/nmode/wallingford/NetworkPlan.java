package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.cholsey.LearningRules;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import nmode.donnington.Spec;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What kind of networks a run evolves.
 *
 * @param learningRule its name, or null
 * @param start the first network, or null for one with inputs and outputs only; its kind replaces the other values
 * @param mirror the two sides that share one controller, or null
 * @param modules the parts of the networks, or null for networks in one piece. Has its own first networks and mirrored
 *     places, so the first network and the mirror must be null
 */
public record NetworkPlan(
    Transfer transfer, SynapseMode synapseMode, String learningRule, Genome start, Mirror mirror, ModulePlan modules) {
  public static final NetworkPlan STANDARD = new NetworkPlan(Transfer.TANH, SynapseMode.CONVENTIONAL, null, null);

  public NetworkPlan {
    Objects.requireNonNull(transfer, "transfer");
    Objects.requireNonNull(synapseMode, "synapseMode");
    if (start != null) {
      transfer = start.transfer();
      synapseMode = start.synapseMode();
      learningRule = start.learningRule();
    }
    if (modules != null) {
      if (start != null || mirror != null) {
        throw new IllegalArgumentException("modules: cannot be used together with a start network or a mirror");
      }
      if (synapseMode != SynapseMode.CONVENTIONAL || learningRule != null) {
        throw new IllegalArgumentException("modules: work only with conventional synapses and no learning rule");
      }
    }
    if (learningRule != null) {
      LearningRules.named(learningRule); // Better now than after the first generation.
    }
  }

  public NetworkPlan(Transfer transfer, SynapseMode synapseMode, String learningRule, Genome start) {
    this(transfer, synapseMode, learningRule, start, null, null);
  }

  public NetworkPlan withMirror(Mirror value) {
    return new NetworkPlan(transfer, synapseMode, learningRule, start, value, modules);
  }

  public NetworkPlan withModules(ModulePlan value) {
    return new NetworkPlan(transfer, synapseMode, learningRule, start, mirror, value);
  }

  public static NetworkPlan from(Genome start) {
    return new NetworkPlan(start.transfer(), start.synapseMode(), start.learningRule(), start);
  }

  Body first(Spec spec, Values settings) {
    if (modules == null) {
      return new Body(firstNetwork(spec, settings), null);
    }
    modules.check(spec);
    return Body.of(
        modules,
        Modules.first(
            modules, transfer, NeuronGene.of(NeuronType.OUTPUT).withParameters(Mutation.ruleStart(settings))));
  }

  private Genome firstNetwork(Spec spec, Values settings) {
    int inputs = spec.sensors().size();
    int outputs = spec.motors().size();
    if (start != null) {
      if (start.count(NeuronType.INPUT) != inputs || start.count(NeuronType.OUTPUT) != outputs) {
        throw new IllegalArgumentException(
            "The start network has %d inputs and %d outputs, but the task needs %d and %d"
                .formatted(start.count(NeuronType.INPUT), start.count(NeuronType.OUTPUT), inputs, outputs));
      }
      if (mirror != null) {
        mirror.check(start);
      }
      return start;
    }
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < inputs + outputs; i++) {
      neurons.add(
          NeuronGene.of(i < inputs ? NeuronType.INPUT : NeuronType.OUTPUT)
              .withParameters(Mutation.ruleStart(settings)));
    }
    return new Genome(transfer, synapseMode, learningRule, List.of(), neurons, List.of());
  }
}
