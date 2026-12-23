package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cholsey.LearningRuleInterface;
import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import cholsey.SynapseMode;
import cholsey.Transferfunction;
import isee.cholsey.Genome;
import isee.cholsey.Learning;
import isee.cholsey.LearningRule;
import isee.cholsey.Network;
import isee.cholsey.NeuronGene;
import isee.cholsey.RuleParameters;
import isee.cholsey.SynapseGene;
import isee.cholsey.SynapseType;
import isee.cholsey.Transfer;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Vector;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The new network beside the old one: 1,000 random networks, 10,000 free steps each, equal to the last bit. */
class NewNetworkTest {
  private static final int NETWORKS = 1000;
  private static final int STEPS = 10_000;

  private static final PrintStream OUT = System.out;

  /** Without a rule, the old code prints a line for every dynamic neuron in every step. */
  @BeforeAll
  static void silence() {
    System.setOut(new PrintStream(OutputStream.nullOutputStream()));
  }

  @AfterAll
  static void restore() {
    System.setOut(OUT);
  }

  @Test
  void runsLikeTheOldNetwork() {
    var moving = new AtomicIntegerArray(4);
    IntStream.range(0, NETWORKS)
        .parallel()
        .forEach(
            n -> {
              var random = new Random(70_000 + n);
              Net old = randomNet(random, n);
              var network = new Network(genome(old));
              start(old, network, random);
              if (run(old, network, random, "network " + n)) {
                moving.incrementAndGet(n % 4);
              }
            });
    // The comparison means little for networks that stand still. Without changing inputs most of them would.
    assertTrue(IntStream.range(0, 4).allMatch(i -> moving.get(i) > 200), () -> "moving: " + moving);
  }

  /** The only old rule is empty, so this uses one that needs every parameter, once in the old and once in the new form. */
  @Test
  void learnsLikeTheOldNetwork() {
    for (int n = 0; n < 100; n++) {
      var random = new Random(80_000 + n);
      try (var selected = new LearningRules.Selection(0)) {
        Net old = randomNet(random, 4 * n + 2 + n % 2);
        for (int i = 0; i < old.size(); i++) {
          Old.set(old.getNeuron(i), "learningRule", new OldRule());
        }
        var network = new Network(genome(old), new NewRule());
        start(old, network, random);
        run(old, network, random, "learning network " + n);
        for (int i = 0; i < old.size(); i++) {
          assertEquals(old.getNeuron(i).getBias(), network.bias(i));
          assertEquals(old.getNeuron(i).getTransmitterLevel(), network.transmitter(i));
          assertEquals(old.getNeuron(i).getReceptorLevel(), network.receptor(i));
        }
      }
    }
  }

  private static boolean run(Net old, Network network, Random random, String name) {
    double last = 0;
    boolean moves = false;
    for (int step = 0; step < STEPS; step++) {
      for (int i = 0; i < network.inputs(); i++) {
        double value = 2 * random.nextDouble() - 1;
        old.setInputNeuronValue(i, value);
        network.setInput(i, value);
      }
      old.process();
      network.step();
      for (int i = 0; i < network.size(); i++) {
        Neuron neuron = old.getNeuron(i);
        if (neuron.getActivation() != network.activation(i) || neuron.getOutput() != network.output(i)) {
          throw new AssertionError(
              "%s, step %d, neuron %d: activation %s and %s, output %s and %s"
                  .formatted(name, step, i, neuron.getActivation(), network.activation(i), neuron.getOutput(),
                      network.output(i)));
        }
      }
      double out = network.getOutput(0);
      moves = step == STEPS - 1 ? out != last : moves;
      last = out;
    }
    return moves;
  }

  private static void start(Net old, Network network, Random random) {
    for (int i = 0; i < old.size(); i++) {
      double activation = 2 * random.nextDouble() - 1;
      old.getNeuron(i).setActivation(activation);
      network.setActivation(i, activation);
    }
  }

  private static Net randomNet(Random random, int index) {
    var net = new Net();
    net.setTransferfunction(index % 2 == 0 ? Transferfunction.TANH : Transferfunction.SIGM);
    net.setSynapseMode(index % 4 < 2 ? SynapseMode.CONVENTIONAL : SynapseMode.DYNAMIC);
    add(net, random, NeuronType.INPUT, 1 + random.nextInt(4));
    add(net, random, NeuronType.OUTPUT, 1 + random.nextInt(3));
    add(net, random, NeuronType.READ_BUFFER, random.nextInt(2));
    add(net, random, NeuronType.HIDDEN, random.nextInt(8));
    double density = 0.2 + 0.6 * random.nextDouble();
    // In random order, because the order of the additions matters.
    var pairs = new ArrayList<int[]>();
    for (int s = 0; s < net.size(); s++) {
      for (int t = 0; t < net.size(); t++) {
        pairs.add(new int[] {s, t});
      }
    }
    Collections.shuffle(pairs, random);
    for (int[] pair : pairs) {
      Neuron source = net.getNeuron(pair[0]);
      if (source.getNeuronType() != NeuronType.READ_BUFFER && random.nextDouble() < density) {
        Synapse synapse =
            net.addSynapse(source, net.getNeuron(pair[1]), 3 * random.nextGaussian(), ProcessMode.DYNAMIC);
        synapse.setSynapseType(
            random.nextBoolean() ? cholsey.SynapseType.EXCITATORY : cholsey.SynapseType.INHIBITORY);
      }
    }
    return net;
  }

  private static void add(Net net, Random random, NeuronType type, int count) {
    for (int i = 0; i < count; i++) {
      Neuron neuron =
          net.addNeuron(
              random.nextGaussian(), 3 * random.nextDouble(), 3 * random.nextDouble(), ProcessMode.DYNAMIC, type);
      neuron.setKappa(random.nextBoolean() ? 0 : 1.8 * random.nextDouble() - 0.9);
      neuron.setAlpha(random.nextDouble());
      neuron.setBeta(random.nextDouble());
      neuron.setGamma(random.nextDouble());
      neuron.setDelta(random.nextDouble());
      neuron.setMy(random.nextDouble());
      neuron.setNy(random.nextDouble());
    }
  }

  static Genome genome(Net old) {
    var neurons = new ArrayList<NeuronGene>();
    var synapses = new ArrayList<SynapseGene>();
    for (int i = 0; i < old.size(); i++) {
      Neuron n = old.getNeuron(i);
      neurons.add(
          NeuronGene.of(type(n))
              .withBias(n.getBias())
              .withKappa(n.getKappa())
              .withLevels(Old.getDouble(n, "transmitterLevel"), Old.getDouble(n, "receptorLevel"))
              .withParameters(
                  new RuleParameters(n.getAlpha(), n.getBeta(), n.getGamma(), n.getDelta(), n.getMy(), n.getNy())));
    }
    for (Synapse s : Networks.synapses(old)) {
      synapses.add(
          SynapseGene.of(s.getSource().id(), s.getDestination().id(), Old.getDouble(s, "strength"))
              .withType(s.type().sign() > 0 ? SynapseType.EXCITATORY : SynapseType.INHIBITORY));
    }
    return new Genome(
        old.getTransferfunction() == Transferfunction.TANH ? Transfer.TANH : Transfer.SIGMOID,
        old.getSynapseMode() == SynapseMode.DYNAMIC
            ? isee.cholsey.SynapseMode.DYNAMIC
            : isee.cholsey.SynapseMode.CONVENTIONAL,
        null,
        List.of(),
        neurons,
        synapses);
  }

  private static isee.cholsey.NeuronType type(Neuron n) {
    return isee.cholsey.NeuronType.valueOf(n.getNeuronType().toXML().toUpperCase().replace('-', '_'));
  }

  /** Stays small, because the old tanh returns NaN for large activations (bug 3). */
  private static double level(double level, double other, double output, double a, double b, double c) {
    return (0.95 - a * 0.1) * level + b * 0.1 * Math.min(1, Math.abs(output)) + c * 0.01 * other;
  }

  private static final class OldRule implements LearningRuleInterface {
    @Override
    public String getName() {
      return "test";
    }

    @Override
    @SuppressWarnings("unchecked")
    public void calculateLearningParameter(Vector p) {
      double[] v = new double[10];
      for (int i = 0; i < v.length; i++) {
        v[i] = (Double) p.elementAt(i);
      }
      p.setElementAt(0.99 * v[1] + 0.01 * v[9] * v[0], 1);
      p.setElementAt(level(v[2], v[3], v[0], v[4], v[5], v[8]), 2);
      p.setElementAt(level(v[3], v[2], v[0], v[6], v[7], v[8]), 3);
    }
  }

  private static final class NewRule implements LearningRule {
    @Override
    public String name() {
      return "test";
    }

    @Override
    public void update(Learning n) {
      RuleParameters p = n.parameters();
      double transmitter = n.transmitter;
      n.bias = 0.99 * n.bias + 0.01 * p.ny() * n.output();
      n.transmitter = level(transmitter, n.receptor, n.output(), p.alpha(), p.beta(), p.my());
      n.receptor = level(n.receptor, transmitter, n.output(), p.gamma(), p.delta(), p.my());
    }
  }
}
