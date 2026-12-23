package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * The networks of all modules of one individual. {@link #whole} puts them together to the network that controls the
 * robot, so everything that runs, draws or analyses networks needs to know nothing about modules.
 *
 * @param parts the networks, first those of the designs in the plan, in the same order
 * @param uses for each place of the plan the number of its part
 * @param links weights of the direct connections, in the order of the plan, first there and then back
 */
public record Modules(List<Part> parts, List<Integer> uses, List<Double> links) {

  /**
   * @param id stays the same as long as the design lives, so relatives can be found in other individuals
   * @param design number of the design in the plan that it comes from
   */
  public record Part(long id, int design, Genome network) {}

  public Modules {
    parts = List.copyOf(parts);
    uses = List.copyOf(uses);
    links = List.copyOf(links);
  }

  static Modules first(ModulePlan plan, Transfer transfer, NeuronGene neuron) {
    var parts = new ArrayList<Part>();
    for (int d = 0; d < plan.designs().size(); d++) {
      Genome start = plan.designs().get(d).start();
      ModulePlan.Shape shape = plan.shape(d);
      if (start == null) {
        var neurons = new ArrayList<NeuronGene>();
        for (int i = 0; i < shape.fixed(); i++) {
          neurons.add(i < shape.sensors() ? NeuronGene.of(NeuronType.INPUT) : output(neuron));
        }
        start = Genome.of(transfer, neurons, List.of());
      } else if (start.transfer() != transfer || start.synapseMode() != SynapseMode.CONVENTIONAL) {
        throw new IllegalArgumentException(
            "modules: the network of \"%s\" is of another kind than the run".formatted(plan.designs().get(d).name()));
      }
      parts.add(new Part(d, d, start));
    }
    return new Modules(
        parts, plan.places().stream().map(ModulePlan.Place::design).toList(), Collections.nCopies(plan.links(), 0.0));
  }

  private static NeuronGene output(NeuronGene like) {
    return NeuronGene.of(NeuronType.OUTPUT).withParameters(like.parameters());
  }

  /** Changes every design once, however many places it has. */
  Modules mutate(ModulePlan plan, Mutation mutation, RandomGenerator random) {
    var changed = new ArrayList<Part>();
    for (Part part : parts) {
      if (!plan.designs().get(part.design()).evolve()) {
        changed.add(part);
        continue;
      }
      ModulePlan.Shape shape = plan.shape(part.design());
      Genome network = mutation.mutate(part.network(), random, shape::sends, shape::receives);
      changed.add(new Part(part.id(), part.design(), shape.coupling() ? withoutForeign(network, shape) : network));
    }
    return new Modules(changed, uses, links.stream().map(w -> mutation.changeWeight(w, random)).toList());
  }

  /** What belongs to the neighbours of a coupling has its values there, and here only a place. */
  private static Genome withoutForeign(Genome network, ModulePlan.Shape shape) {
    var neurons = new ArrayList<>(network.neurons());
    for (int i = shape.sensors(); i < shape.fixed(); i++) {
      neurons.set(i, NeuronGene.of(NeuronType.OUTPUT));
    }
    return network.with(neurons, network.synapses());
  }

  /**
   * One network for the robot: all sensors, all motors, and then place by place its neurons for signals and its hidden
   * ones.
   */
  Genome whole(ModulePlan plan) {
    int sensors = plan.sensors().size();
    int motors = plan.motors().size();
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < sensors + motors; i++) {
      neurons.add(NeuronGene.of(i < sensors ? NeuronType.INPUT : NeuronType.OUTPUT));
    }
    // Where each neuron of the design is in the whole network, or -1 if it has no counterpart at this place.
    int[][] where = new int[plan.places().size()][];
    for (int p = 0; p < where.length; p++) {
      ModulePlan.Place place = plan.places().get(p);
      Part part = parts.get(uses.get(p));
      ModulePlan.Shape shape = plan.shape(part.design());
      where[p] = new int[part.network().neurons().size()];
      Arrays.fill(where[p], -1);
      for (int i = 0; i < where[p].length; i++) {
        NeuronGene gene = part.network().neurons().get(i);
        if (i < shape.sensors()) {
          where[p][i] = place.sensors().get(i);
        } else if (i < shape.firstIn()) {
          where[p][i] = sensors + place.motors().get(i - shape.sensors());
          neurons.set(where[p][i], gene);
        } else if (!shape.coupling() || i >= shape.fixed()) {
          where[p][i] = neurons.size();
          neurons.add(hidden(gene));
        }
      }
    }
    var synapses = new ArrayList<SynapseGene>();
    connect(plan, where, synapses);
    for (int p = 0; p < where.length; p++) {
      for (SynapseGene s : parts.get(uses.get(p)).network().synapses()) {
        int source = where[p][s.source()];
        int target = where[p][s.target()];
        if (source >= 0 && target >= 0) {
          synapses.add(new SynapseGene(source, target, s.strength(), s.type(), s.process()));
        }
      }
    }
    return parts.getFirst().network().with(neurons, synapses);
  }

  /** Gives the signals of all connections to the neurons of the modules, one after the other. */
  private void connect(ModulePlan plan, int[][] where, List<SynapseGene> synapses) {
    int[] nextIn = new int[where.length];
    int[] nextOut = new int[where.length];
    int link = 0;
    for (ModulePlan.Connection c : plan.connections()) {
      for (int k = 0; k < c.there() + c.back(); k++) {
        int from = k < c.there() ? c.one() : c.other();
        int to = k < c.there() ? c.other() : c.one();
        ModulePlan.Shape sender = plan.shape(parts.get(uses.get(from)).design());
        ModulePlan.Shape receiver = plan.shape(parts.get(uses.get(to)).design());
        if (sender.coupling()) {
          where[from][sender.firstIn() + nextIn[from]++] = where[to][receiver.firstIn() + nextIn[to]++];
        } else if (receiver.coupling()) {
          where[to][receiver.firstOut() + nextOut[to]++] = where[from][sender.firstOut() + nextOut[from]++];
        } else {
          double weight = links.get(link++);
          int source = where[from][sender.firstOut() + nextOut[from]++];
          int target = where[to][receiver.firstIn() + nextIn[to]++];
          if (weight != 0) {
            synapses.add(SynapseGene.of(source, target, weight));
          }
        }
      }
    }
  }

  private static NeuronGene hidden(NeuronGene n) {
    return new NeuronGene(
        NeuronType.HIDDEN, n.bias(), n.kappa(), n.transmitter(), n.receptor(), n.parameters(), n.process(), n.dale());
  }
}
