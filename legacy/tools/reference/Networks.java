package reference;

import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import cholsey.SynapseMode;
import cholsey.Transferfunction;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Random networks and how the old code steps them.
 *
 * <p>Each folder holds the network as CSV (complete), as the XML the old code writes (loses negative kappa), and the
 * state after every step. Recurrent networks can be chaotic, so a tiny difference in one step grows. Compare single
 * steps: start from row t-1, set the inputs to the activation of the input neurons in row t, and expect row t. An
 * input takes effect in the same step, because setting it also updates the output of the input neuron.
 */
public final class Networks {
  static final int COUNT = 40;
  static final int STEPS = 50;

  private Networks() {}

  static void record(Path folder) throws IOException {
    for (int i = 0; i < COUNT; i++) {
      Path target = folder.resolve("net-%03d".formatted(i));
      var random = new Random(1000 + i);
      Net net = randomNet(random, i);
      Files.createDirectories(target);
      Files.writeString(target.resolve("network.xml"), net.toXML() + "\n");
      writeStructure(net, target);
      writeSteps(net, random, target.resolve("steps.csv"));
    }
  }

  private static Net randomNet(Random random, int index) {
    var net = new Net();
    // Every fourth network uses dynamic synapses, every second one the sigmoid.
    net.setSynapseMode(index % 4 == 3 ? SynapseMode.DYNAMIC : SynapseMode.CONVENTIONAL);
    net.setTransferfunction(index % 2 == 0 ? Transferfunction.TANH : Transferfunction.SIGM);
    addNeurons(net, random, NeuronType.INPUT, 1 + random.nextInt(4));
    addNeurons(net, random, NeuronType.OUTPUT, 1 + random.nextInt(3));
    addNeurons(net, random, NeuronType.READ_BUFFER, index % 5 == 4 ? 1 : 0);
    addNeurons(net, random, NeuronType.HIDDEN, random.nextInt(8));
    double density = 0.2 + 0.6 * random.nextDouble();
    for (int t = 0; t < net.size(); t++) {
      for (int s = 0; s < net.size(); s++) {
        Neuron source = net.getNeuron(s);
        Neuron target = net.getNeuron(t);
        if (target.getNeuronType() != NeuronType.INPUT
            && source.getNeuronType() != NeuronType.READ_BUFFER
            && random.nextDouble() < density) {
          net.addSynapse(source, target, 3 * random.nextGaussian(), ProcessMode.DYNAMIC);
        }
      }
    }
    net.setSynapseMode(net.getSynapseMode());
    return net;
  }

  private static void addNeurons(Net net, Random random, NeuronType type, int count) {
    for (int i = 0; i < count; i++) {
      Neuron neuron =
          net.addNeuron(random.nextGaussian(), random.nextDouble(), random.nextDouble(), ProcessMode.DYNAMIC, type);
      if (type != NeuronType.INPUT && random.nextBoolean()) {
        neuron.setKappa(1.8 * random.nextDouble() - 0.9);
      }
    }
  }

  private static void writeStructure(Net net, Path folder) throws IOException {
    try (PrintWriter out =
        Csv.write(
            folder.resolve("neurons.csv"), "neuron,type,bias,kappa,transmitter,receptor,transfer,synapseMode")) {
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
            n.getTransferfunction().toXML(),
            net.getSynapseMode().toXML());
      }
    }
    // "strength" is the stored weight, "effective" what the old code multiplies with (they differ for dynamic synapses).
    try (PrintWriter out = Csv.write(folder.resolve("synapses.csv"), "target,source,strength,effective,type")) {
      for (Synapse s : synapses(net)) {
        Csv.row(
            out,
            s.getDestination().id(),
            s.getSource().id(),
            Old.getDouble(s, "strength"),
            s.strength(),
            s.type() == null ? "" : s.type().toXML());
      }
    }
  }

  static List<Synapse> synapses(Net net) {
    var all = new ArrayList<Synapse>();
    for (int i = 0; i < net.size(); i++) {
      var list = net.getNeuron(i).synapses();
      for (int j = 0; list != null && j < list.size(); j++) {
        all.add(list.synapse(j));
      }
    }
    return all;
  }

  private static void writeSteps(Net net, Random random, Path file) throws IOException {
    var header = new StringBuilder("step");
    for (int i = 0; i < net.size(); i++) {
      header.append(",activation").append(i).append(",output").append(i);
    }
    for (int i = 0; i < net.size(); i++) {
      if (net.getNeuron(i).getNeuronType() != NeuronType.INPUT) {
        net.getNeuron(i).setActivation(2 * random.nextDouble() - 1);
      }
      net.getNeuron(i).setOutput(2 * random.nextDouble() - 1);
    }
    try (PrintWriter out = Csv.write(file, header.toString())) {
      writeState(out, net, 0);
      for (int step = 1; step <= STEPS; step++) {
        for (int i = 0; i < net.getInputNeurons().size(); i++) {
          net.setInputNeuronValue(i, 2 * random.nextDouble() - 1);
        }
        net.process();
        writeState(out, net, step);
      }
    }
  }

  private static void writeState(PrintWriter out, Net net, int step) {
    var values = new ArrayList<Object>();
    values.add(step);
    for (int i = 0; i < net.size(); i++) {
      values.add(net.getNeuron(i).getActivation());
      values.add(net.getNeuron(i).getOutput());
    }
    Csv.row(out, values.toArray());
  }
}
