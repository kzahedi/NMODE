package reference;

import cholsey.LearningRuleClassLoader;
import cholsey.LearningRuleInterface;
import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import cholsey.SynapseMode;
import cholsey.SynapseType;
import cholsey.Transferfunction;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Random networks with dynamic synapses, stepped with each learning rule of the old code.
 *
 * <p>A dynamic synapse has the weight {@code transmitter(source) * receptor(target) * sign}, where the sign is +1 for
 * excitatory and -1 for inhibitory synapses. Seen from outside, an input neuron always has transmitter 1 and receptor
 * 0, a read-buffer neuron transmitter 0 and receptor 1. The stored strength is not used.
 *
 * <p>One step: (1) all activations from the old outputs, levels and biases, (2) the rule, for output and hidden neurons
 * only, (3) all outputs. The rule sees the output before the step and may change bias, transmitter and receptor. The
 * new values count from the next step on.
 *
 * <p>The only rule in the repository is {@code Empty}, the template for own rules. It sets transmitter = 0 and
 * receptor = 0 and ignores all parameters, so from the second step on every synapse has the weight 0. Therefore there
 * are many short runs, each from a new random state. Compare single steps as in {@link Networks}; rows with step 0
 * start a new run.
 */
public final class LearningRules {
  static final int COUNT = 4;
  static final int RUNS = 10;
  static final int STEPS = 4;
  static final List<String> PARAMETERS = List.of("alpha", "beta", "gamma", "delta", "my", "ny");
  static final List<String> STATE = List.of("activation", "output", "bias", "transmitter", "receptor");

  private static final LearningRuleClassLoader LOADER = new LearningRuleClassLoader();

  private LearningRules() {}

  static void record(Path folder) throws IOException {
    List<LearningRuleInterface> rules = rules();
    try (PrintWriter out = Csv.write(folder.resolve("rules.csv"), "rule,name")) {
      for (LearningRuleInterface rule : rules) {
        Csv.row(out, rule.getClass().getSimpleName(), rule.getName());
      }
    }
    for (int r = 0; r < rules.size(); r++) {
      try (var selected = new Selection(r)) {
        for (int i = 0; i < COUNT; i++) {
          Path target = folder.resolve(rules.get(r).getClass().getSimpleName()).resolve("net-%03d".formatted(i));
          var random = new Random(2000 + i);
          Net net = randomNet(random, i);
          Files.createDirectories(target);
          Files.writeString(target.resolve("network.xml"), net.toXML() + "\n");
          writeStructure(net, target);
          writeSteps(net, random, target.resolve("steps.csv"));
        }
      }
    }
  }

  static List<LearningRuleInterface> rules() {
    var rules = new ArrayList<LearningRuleInterface>();
    for (Object rule : LOADER.getClasses()) {
      rules.add((LearningRuleInterface) rule);
    }
    return rules;
  }

  static int selected() {
    return LOADER.getSelectedIndex();
  }

  /**
   * Selects a rule for the whole program until it is closed. -1 is no rule. Neurons look up the rule when they are
   * created, so create the network after this.
   */
  static final class Selection implements AutoCloseable {
    private final int previous = LOADER.getSelectedIndex();

    Selection(int index) {
      // Not with the setter, because that one fails for -1.
      Old.set(LOADER, "selectedIndex", index);
    }

    @Override
    public void close() {
      Old.set(LOADER, "selectedIndex", previous);
    }
  }

  private static Net randomNet(Random random, int index) {
    var net = new Net();
    net.setSynapseMode(SynapseMode.DYNAMIC);
    net.setTransferfunction(index % 2 == 0 ? Transferfunction.TANH : Transferfunction.SIGM);
    addNeurons(net, random, NeuronType.INPUT, 1 + random.nextInt(3));
    addNeurons(net, random, NeuronType.OUTPUT, 1 + random.nextInt(3));
    addNeurons(net, random, NeuronType.READ_BUFFER, index / 2);
    addNeurons(net, random, NeuronType.HIDDEN, 2 + random.nextInt(4));
    for (int t = 0; t < net.size(); t++) {
      for (int s = 0; s < net.size(); s++) {
        Neuron source = net.getNeuron(s);
        Neuron target = net.getNeuron(t);
        if (target.getNeuronType() != NeuronType.INPUT
            && source.getNeuronType() != NeuronType.READ_BUFFER
            && random.nextDouble() < 0.6) {
          Synapse synapse = net.addSynapse(source, target, 3 * random.nextGaussian(), ProcessMode.DYNAMIC);
          synapse.setSynapseType(random.nextBoolean() ? SynapseType.EXCITATORY : SynapseType.INHIBITORY);
        }
      }
    }
    return net;
  }

  private static void addNeurons(Net net, Random random, NeuronType type, int count) {
    for (int i = 0; i < count; i++) {
      Neuron neuron =
          net.addNeuron(random.nextGaussian(), random.nextDouble(), random.nextDouble(), ProcessMode.DYNAMIC, type);
      neuron.setAlpha(random.nextDouble());
      neuron.setBeta(random.nextDouble());
      neuron.setGamma(random.nextDouble());
      neuron.setDelta(random.nextDouble());
      neuron.setMy(random.nextDouble());
      neuron.setNy(random.nextDouble());
      if (type != NeuronType.INPUT && random.nextBoolean()) {
        neuron.setKappa(1.8 * random.nextDouble() - 0.9);
      }
    }
  }

  private static void writeStructure(Net net, Path folder) throws IOException {
    try (PrintWriter out =
        Csv.write(
            folder.resolve("neurons.csv"),
            "neuron,type,bias,kappa,transmitter,receptor," + String.join(",", PARAMETERS) + ",transfer,synapseMode")) {
      for (int i = 0; i < net.size(); i++) {
        Neuron n = net.getNeuron(i);
        Csv.row(
            out,
            i,
            n.getNeuronType().toXML(),
            n.getBias(),
            n.getKappa(),
            n.getTransmitterLevel(),
            n.getReceptorLevel(),
            n.getAlpha(),
            n.getBeta(),
            n.getGamma(),
            n.getDelta(),
            n.getMy(),
            n.getNy(),
            n.getTransferfunction().toXML(),
            net.getSynapseMode().toXML());
      }
    }
    try (PrintWriter out = Csv.write(folder.resolve("synapses.csv"), "target,source,strength,effective,type")) {
      for (Synapse s : Networks.synapses(net)) {
        Csv.row(
            out,
            s.getDestination().id(),
            s.getSource().id(),
            Old.getDouble(s, "strength"),
            s.strength(),
            s.type().toXML());
      }
    }
  }

  private static void writeSteps(Net net, Random random, Path file) throws IOException {
    var header = new StringBuilder("run,step");
    for (int i = 0; i < net.size(); i++) {
      for (String name : STATE) {
        header.append(',').append(name).append(i);
      }
    }
    try (PrintWriter out = Csv.write(file, header.toString())) {
      for (int run = 0; run < RUNS; run++) {
        for (int i = 0; i < net.size(); i++) {
          Neuron neuron = net.getNeuron(i);
          if (neuron.getNeuronType() != NeuronType.INPUT) {
            neuron.setBias(random.nextGaussian());
            neuron.setTransmitterLevel(2 * random.nextDouble());
            neuron.setReceptorLevel(2 * random.nextDouble());
            neuron.setActivation(2 * random.nextDouble() - 1);
          }
          neuron.setOutput(2 * random.nextDouble() - 1);
        }
        writeState(out, net, run, 0);
        for (int step = 1; step <= STEPS; step++) {
          for (int i = 0; i < net.getInputNeurons().size(); i++) {
            net.setInputNeuronValue(i, 2 * random.nextDouble() - 1);
          }
          net.process();
          writeState(out, net, run, step);
        }
      }
    }
  }

  private static void writeState(PrintWriter out, Net net, int run, int step) {
    var values = new ArrayList<Object>(List.of(run, step));
    for (int i = 0; i < net.size(); i++) {
      Neuron n = net.getNeuron(i);
      values.addAll(
          List.of(n.getActivation(), n.getOutput(), n.getBias(), n.getTransmitterLevel(), n.getReceptorLevel()));
    }
    Csv.row(out, values.toArray());
  }
}
