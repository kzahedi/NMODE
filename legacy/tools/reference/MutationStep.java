package reference;

import Evolution.EvoObject;
import Evolution.Population;
import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import cholsey.SynapseMode;
import cholsey.Transferfunction;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * One mutation step with the default settings: many offspring of the same ten parents.
 *
 * <p>Thirty complete runs do not notice small mistakes in the mutation, such as a weight step of 0.25 instead of 0.2.
 * Many single steps do. All weights of the parents are 2 or -2, so every change of a weight can be seen.
 */
public final class MutationStep {
  static final int OFFSPRING = 5000;
  private static final int PARENTS = 10;
  private static final double WEIGHT = 2;
  private static final List<String> COLUMNS =
      List.of("neurons", "synapses", "unchangedWeights", "weightChange", "bias");

  private MutationStep() {}

  static void record(Path folder) throws IOException {
    write(folder.resolve("mutation-step.csv"), 1000, settings -> {});
  }

  static void write(Path file, long seed, Consumer<Population> settings) throws IOException {
    var parentRandom = new Random(77);
    var parents = new Net[PARENTS];
    for (int i = 0; i < PARENTS; i++) {
      parents[i] = parent(parentRandom, i % 4);
    }
    var random = new Random(seed);
    var gauss = Old.gauss(seed + 1);
    try (PrintWriter out = Csv.write(file, "parent," + String.join(",", COLUMNS))) {
      for (int i = 0; i < OFFSPRING; i++) {
        Population population = Old.population("p", 50, 0);
        Old.set(population, "uniRand", random);
        Old.set(population, "gaussRand", gauss);
        settings.accept(population);
        EvoObject individual = population.getParents().object(0);
        individual.setNet(parents[i % PARENTS].copy());
        individual.setCount(1);
        population.reproduction();
        population.variation();
        writeRow(out, i % PARENTS, population.getOffspring().object(0).getNet());
      }
    }
  }

  private static void writeRow(PrintWriter out, int parent, Net net) {
    List<Synapse> synapses = Networks.synapses(net);
    // New synapses start far from 2, so a small difference means a mutated old one.
    double[] changes =
        synapses.stream()
            .mapToDouble(s -> Math.abs(Math.abs(s.strength()) - WEIGHT))
            .filter(change -> change > 0 && change < 1)
            .toArray();
    long unchanged = synapses.stream().filter(s -> Math.abs(s.strength()) == WEIGHT).count();
    double bias = 0;
    for (int i = 0; i < net.size(); i++) {
      bias += Math.abs(net.getNeuron(i).getBias());
    }
    double sum = 0;
    for (double change : changes) {
      sum += change;
    }
    Csv.row(
        out, parent, net.size(), synapses.size(), unchanged / (double) Math.max(1, synapses.size()),
        sum / Math.max(1, changes.length), bias);
  }

  private static Net parent(Random random, int hidden) {
    var net = new Net();
    net.setSynapseMode(SynapseMode.CONVENTIONAL);
    net.setTransferfunction(Transferfunction.TANH);
    for (int i = 0; i < 4; i++) {
      net.addNeuron(NeuronType.INPUT);
    }
    for (int i = 0; i < 2; i++) {
      net.addNeuron(NeuronType.OUTPUT);
    }
    for (int i = 0; i < hidden; i++) {
      net.addNeuron(NeuronType.HIDDEN);
    }
    for (int t = 4; t < net.size(); t++) {
      for (int s = 0; s < net.size(); s++) {
        if (random.nextDouble() < 0.5) {
          Neuron source = net.getNeuron(s);
          net.addSynapse(source, net.getNeuron(t), random.nextBoolean() ? WEIGHT : -WEIGHT, ProcessMode.DYNAMIC);
        }
      }
    }
    return net;
  }

  /** The columns in which the two samples differ, with the same threshold as {@link Comparison}. */
  static List<String> differences(List<Csv.Row> rows, List<Csv.Row> reference) {
    return COLUMNS.stream()
        .filter(c -> !(Comparison.mannWhitney(column(rows, c), column(reference, c)) >= Comparison.THRESHOLD))
        .toList();
  }

  private static double[] column(List<Csv.Row> rows, String name) {
    return rows.stream().mapToDouble(r -> r.number(name)).toArray();
  }
}
