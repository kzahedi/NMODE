package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.donnington.Channel;
import nmode.donnington.Spec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/**
 * Two sides of a robot that share one controller. Evolution changes one side, and the other becomes the same.
 *
 * <p>Each side gets its own sensors, those in the middle, and the outputs of the other side one step later. So the
 * sides can work in turns, but nothing says that they should.
 *
 * @param inputs pairs of inputs: the one of the first side, the same one of the other side
 * @param outputs pairs of outputs; every output must be in one
 */
public record Mirror(List<Pair> inputs, List<Pair> outputs) {

  /** Counted from 0 among the inputs or among the outputs. */
  public record Pair(int one, int other) {}

  public Mirror {
    inputs = List.copyOf(inputs);
    outputs = List.copyOf(outputs);
  }

  /** Finds the pairs by their names, for example "front left knee" and "front right knee". */
  public static Mirror of(Spec spec, String one, String other) {
    if (one.isBlank() || other.isBlank() || one.equals(other)) {
      throw new IllegalArgumentException("mirror: needs two different words, like left/right");
    }
    List<Pair> outputs = pairs(spec.motors(), one, other);
    if (outputs.isEmpty() || 2 * outputs.size() != spec.motors().size()) {
      throw new IllegalArgumentException(
          "mirror: every motor needs \"%s\" or \"%s\" in its name. The motors are %s"
              .formatted(one, other, spec.motors().stream().map(Channel::name).toList()));
    }
    return new Mirror(pairs(spec.sensors(), one, other), outputs);
  }

  private static List<Pair> pairs(List<Channel> channels, String one, String other) {
    List<String> names = channels.stream().map(Channel::name).toList();
    var pairs = new ArrayList<Pair>();
    for (int i = 0; i < names.size(); i++) {
      if (names.get(i).contains(one)) {
        String partner = names.get(i).replace(one, other);
        int found = names.indexOf(partner);
        if (found < 0) {
          throw new IllegalArgumentException(
              "mirror: \"%s\" has no partner \"%s\"".formatted(names.get(i), partner));
        }
        pairs.add(new Pair(i, found));
      }
    }
    return pairs;
  }

  /**
   * One side as a network of its own. Its inputs are those of the side, those in the middle, and at the end the outputs
   * of the other side.
   */
  Genome half(Genome full) {
    Sides sides = sides(full.count(NeuronType.INPUT), full.count(NeuronType.HIDDEN) / 2, full);
    int[] back = new int[full.neurons().size()];
    Arrays.fill(back, -1);
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < sides.one.length; i++) {
      back[sides.one[i]] = i;
      neurons.add(i < sides.inputs && i >= sides.sensors
          ? NeuronGene.of(NeuronType.INPUT)
          : full.neurons().get(sides.one[i]));
    }
    var synapses = new ArrayList<SynapseGene>();
    for (SynapseGene s : full.synapses()) {
      int target = back[s.target()];
      if (target < sides.inputs) {
        continue; // Into the other side, or into an output of the other side.
      }
      int source = back[s.source()];
      if (source < 0) {
        throw new IllegalArgumentException("mirror: synapse %d -> %d crosses the sides".formatted(s.source(), s.target()));
      }
      synapses.add(new SynapseGene(source, target, s.strength(), s.type(), s.process()));
    }
    return full.with(neurons, synapses);
  }

  /** Both sides. The hidden neurons of the first side come before those of the other. */
  Genome full(Genome half) {
    int middle = half.count(NeuronType.INPUT) - inputs.size() - outputs.size();
    int all = 2 * inputs.size() + middle;
    int hidden = half.count(NeuronType.HIDDEN);
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < all + 2 * outputs.size() + 2 * hidden; i++) {
      neurons.add(null);
    }
    Sides sides = sides(all, hidden, null);
    for (int i = 0; i < sides.one.length; i++) {
      if (i < sides.sensors || i >= sides.inputs) {
        neurons.set(sides.one[i], half.neurons().get(i));
        neurons.set(sides.other[i], half.neurons().get(i));
      }
    }
    var synapses = new ArrayList<SynapseGene>();
    for (int[] side : List.of(sides.one, sides.other)) {
      for (SynapseGene s : half.synapses()) {
        synapses.add(new SynapseGene(side[s.source()], side[s.target()], s.strength(), s.type(), s.process()));
      }
    }
    return half.with(neurons, synapses);
  }

  /** Complains if the two sides differ. */
  void check(Genome full) {
    if (full.count(NeuronType.HIDDEN) % 2 != 0) {
      throw new IllegalArgumentException("mirror: the sides of the start network have different numbers of neurons");
    }
    Genome again = full(half(full));
    if (!again.neurons().equals(full.neurons())
        || !new HashSet<>(again.synapses()).equals(new HashSet<>(full.synapses()))) {
      throw new IllegalArgumentException("mirror: the two sides of the start network differ");
    }
  }

  /**
   * Where the neurons of one side are in the whole network.
   *
   * @param sensors how many of them are sensors
   * @param inputs how many are inputs: the sensors and the outputs of the other side
   */
  private record Sides(int[] one, int[] other, int sensors, int inputs) {}

  private Sides sides(int allInputs, int hidden, Genome full) {
    var paired = new HashSet<Integer>();
    inputs.forEach(p -> {
      paired.add(p.one());
      paired.add(p.other());
    });
    var one = new ArrayList<Integer>();
    var other = new ArrayList<Integer>();
    for (Pair p : inputs) {
      one.add(p.one());
      other.add(p.other());
    }
    for (int i = 0; i < allInputs; i++) {
      if (!paired.contains(i)) {
        one.add(i);
        other.add(i);
      }
    }
    int sensors = one.size();
    for (Pair p : outputs) {
      one.add(allInputs + p.other());
      other.add(allInputs + p.one());
    }
    int ownInputs = one.size();
    for (Pair p : outputs) {
      one.add(allInputs + p.one());
      other.add(allInputs + p.other());
    }
    int first = allInputs + 2 * outputs.size();
    for (int i = 0; i < hidden; i++) {
      one.add(first + i);
      other.add(first + hidden + i);
    }
    if (full != null) {
      for (int i = 0; i < full.neurons().size(); i++) {
        NeuronType expected =
            i < allInputs ? NeuronType.INPUT : i < first ? NeuronType.OUTPUT : NeuronType.HIDDEN;
        if (full.neurons().get(i).type() != expected) {
          throw new IllegalArgumentException("mirror: needs the inputs first, then the outputs, then hidden neurons");
        }
      }
    }
    return new Sides(ints(one), ints(other), sensors, ownInputs);
  }

  private static int[] ints(List<Integer> list) {
    return list.stream().mapToInt(i -> i).toArray();
  }
}
