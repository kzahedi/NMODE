package mockup;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** A network: inputs first, then one output, then hidden neurons. */
record Genome(int inputs, int hidden, List<Synapse> synapses, List<Double> bias) {

  record Synapse(int from, int to, double weight) {}

  /** Typical size of a new weight. */
  private static final double NEW = 0.3;

  static Genome empty(int inputs) {
    return new Genome(inputs, 0, List.of(), List.of(0.0));
  }

  /** The best controllers I calculated beforehand, for poles that the stand-in evolution does not learn. */
  static Genome prepared(int segments) {
    double[] w =
        switch (segments) {
          case 1 -> new double[] {2.017, 1.912, 2.579, 0.595};
          case 2 -> new double[] {-0.921, 2.631, -3.561, -1.404, 0.109, -0.576};
          default -> new double[] {0.399, 3.212, -8.728, 6.189, 0.678, 0.136, -0.564, 0.701};
        };
    var synapses = new ArrayList<Synapse>();
    for (int i = 0; i < w.length; i++) {
      synapses.add(new Synapse(i, w.length, w[i]));
    }
    return new Genome(w.length, 0, List.copyOf(synapses), List.of(0.0));
  }

  int neurons() {
    return inputs + 1 + hidden;
  }

  int output() {
    return inputs;
  }

  Genome withWeight(int index, double weight) {
    var changed = new ArrayList<>(synapses);
    Synapse s = changed.get(index);
    changed.set(index, new Synapse(s.from, s.to, weight));
    return new Genome(inputs, hidden, List.copyOf(changed), bias);
  }

  Genome mutate(RandomGenerator random, Settings settings) {
    int count = hidden;
    var newBias = new ArrayList<>(bias);
    var list = new ArrayList<>(synapses);
    // Remove a hidden neuron with its synapses.
    if (count > 0 && random.nextDouble() < settings.get(Settings.Key.DELETE_NEURON)) {
      int gone = inputs + 1 + random.nextInt(count);
      list.removeIf(s -> s.from == gone || s.to == gone);
      list.replaceAll(s -> new Synapse(s.from > gone ? s.from - 1 : s.from, s.to > gone ? s.to - 1 : s.to, s.weight));
      newBias.remove(gone - inputs);
      count--;
    }
    if (count < 6 && random.nextDouble() < settings.get(Settings.Key.INSERT_NEURON)) {
      int added = inputs + 1 + count++;
      newBias.add(0.0);
      list.add(new Synapse(random.nextInt(added), added, NEW * random.nextGaussian()));
      list.add(new Synapse(added, inputs, NEW * random.nextGaussian()));
    }
    list.removeIf(s -> random.nextDouble() < settings.get(Settings.Key.DELETE_SYNAPSE) / 4);
    if (random.nextDouble() < settings.get(Settings.Key.INSERT_SYNAPSE)) {
      int from = random.nextInt(inputs + 1 + count);
      int to = inputs + random.nextInt(1 + count);
      if (list.stream().noneMatch(s -> s.from == from && s.to == to)) {
        list.add(new Synapse(from, to, NEW * random.nextGaussian()));
      }
    }
    double step = settings.get(Settings.Key.WEIGHT_STEP);
    list.replaceAll(s -> new Synapse(s.from, s.to, Math.clamp(s.weight + step * random.nextGaussian(), -10, 10)));
    newBias.replaceAll(b -> Math.clamp(b + 0.1 * step * random.nextGaussian(), -10, 10));
    return new Genome(inputs, count, List.copyOf(list), List.copyOf(newBias));
  }

  /** Name of a neuron for people. */
  String name(int neuron) {
    int segments = inputs / 2 - 1;
    if (neuron == output()) {
      return "Force";
    }
    if (neuron > output()) {
      return "Hidden " + (neuron - inputs);
    }
    String number = segments == 1 ? "" : " " + (neuron > segments ? neuron - segments - 1 : neuron);
    return neuron == 0 ? "Position"
        : neuron <= segments ? "Angle" + number
        : neuron == segments + 1 ? "Speed" : "Rotation" + number;
  }

  /** The network while it runs. */
  static final class Brain {
    private final Genome genome;
    private double[] state;
    private double[] next;

    Brain(Genome genome) {
      this.genome = genome;
      state = new double[genome.neurons()];
      next = new double[genome.neurons()];
    }

    /** Continues with other weights but the same activity. */
    Brain with(Genome changed) {
      var brain = new Brain(changed);
      brain.state = state.clone();
      return brain;
    }

    double[] state() {
      return state;
    }

    double step(double[] sensors) {
      System.arraycopy(sensors, 0, state, 0, genome.inputs);
      System.arraycopy(sensors, 0, next, 0, genome.inputs);
      for (int i = genome.inputs; i < next.length; i++) {
        next[i] = genome.bias.get(i - genome.inputs);
      }
      for (int i = 0; i < genome.synapses.size(); i++) {
        Synapse s = genome.synapses.get(i);
        next[s.to] += s.weight * state[s.from];
      }
      for (int i = genome.inputs; i < next.length; i++) {
        next[i] = Math.tanh(next[i]);
      }
      double[] old = state;
      state = next;
      next = old;
      return state[genome.output()];
    }
  }
}
