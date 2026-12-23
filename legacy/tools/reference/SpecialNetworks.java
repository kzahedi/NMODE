package reference;

import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.SynapseMode;
import cholsey.SynapseType;
import cholsey.Transferfunction;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Networks for the cases that the random ones in {@link Networks} never contain. Same files, same conventions.
 *
 * <p>There, dynamic synapses always come with the sigmoid and are always inhibitory, no two synapses connect the same
 * neurons, read buffers feed nothing, no synapse ends at an input neuron and |kappa| stays below 0.9. Evolution does
 * not create most of these cases either, but the editor and the XML files allow them.
 */
public final class SpecialNetworks {

  private SpecialNetworks() {}

  static void record(Path folder) throws IOException {
    for (var entry : networks().entrySet()) {
      Path target = folder.resolve(entry.getKey());
      Net net = entry.getValue();
      Files.createDirectories(target);
      Files.writeString(target.resolve("network.xml"), net.toXML() + "\n");
      Networks.writeStructure(net, target);
      Path steps = target.resolve("steps.csv");
      Networks.writeSteps(net, new Random(entry.getKey().hashCode()), steps);
      if (Files.readString(steps).contains("NaN")) {
        throw new IllegalStateException(entry.getKey() + " runs into the NaN of the old tanh");
      }
    }
  }

  static Map<String, Net> networks() {
    var all = new LinkedHashMap<String, Net>();
    var random = new Random(3);
    var tanh = Transferfunction.TANH;
    var sigm = Transferfunction.SIGM;
    var conventional = SynapseMode.CONVENTIONAL;
    var dynamic = SynapseMode.DYNAMIC;

    // Dynamic synapses of both types: weight = transmitter(source) * receptor(target), negative if inhibitory.
    all.put("dynamic-tanh", randomNet(random, 2, tanh, dynamic, 1));
    all.put("dynamic-sigm", randomNet(random, 2, sigm, dynamic, 1));
    // Activations around 0, and up to several hundred (tanh) or thousand (sigmoid). Above 709 the old tanh returns NaN
    // (bug 3), so tanh stays below.
    all.put("small-weights-tanh", randomNet(random, 2, tanh, conventional, 0.05));
    all.put("small-weights-sigm", randomNet(random, 2, sigm, conventional, 0.05));
    all.put("large-weights-tanh", randomNet(random, 2, tanh, conventional, 12));
    all.put("large-weights-sigm", randomNet(random, 2, sigm, conventional, 500));
    all.put("no-input", randomNet(random, 0, tanh, conventional, 2));

    for (SynapseMode mode : new SynapseMode[] {conventional, dynamic}) {
      // Several synapses between the same two neurons add up.
      Net parallel = randomNet(random, 2, tanh, mode, 1);
      connect(parallel, random, null, null);
      all.put("parallel-" + mode.toXML(), parallel);
      // A read buffer works as a source with conventional synapses. Its transmitter level counts as 0, so not with
      // dynamic ones. It does not feed itself here: nothing would bound its activation.
      Net readBuffer = randomNet(random, 2, tanh, mode, 1);
      connect(readBuffer, random, NeuronType.READ_BUFFER, null);
      all.put("read-buffer-as-source-" + mode.toXML(), readBuffer);
      // Synapses that end at an input neuron have no effect.
      Net intoInput = randomNet(random, 2, tanh, mode, 1);
      connect(intoInput, random, null, NeuronType.INPUT);
      all.put("synapses-into-input-" + mode.toXML(), intoInput);
    }

    double[] kappas = {1, -1, 1.05, -1.05, 0.5, -0.5, 0};
    Net wideKappa = randomNet(random, 2, tanh, conventional, 0.5);
    Net noSynapses = emptyNet(random, 2, tanh, conventional);
    for (Net net : new Net[] {wideKappa, noSynapses}) {
      for (int i = 2; i < net.size(); i++) {
        net.getNeuron(i).setKappa(kappas[i - 2]);
      }
    }
    all.put("wide-kappa", wideKappa);
    all.put("no-synapses", noSynapses);
    return all;
  }

  /** The given number of inputs, then 2 outputs, 1 read buffer and 4 hidden neurons. */
  private static Net emptyNet(Random random, int inputs, Transferfunction transfer, SynapseMode mode) {
    var net = new Net();
    net.setSynapseMode(mode);
    net.setTransferfunction(transfer);
    addNeurons(net, random, NeuronType.INPUT, inputs);
    addNeurons(net, random, NeuronType.OUTPUT, 2);
    addNeurons(net, random, NeuronType.READ_BUFFER, 1);
    addNeurons(net, random, NeuronType.HIDDEN, 4);
    return net;
  }

  private static void addNeurons(Net net, Random random, NeuronType type, int count) {
    for (int i = 0; i < count; i++) {
      Neuron neuron =
          net.addNeuron(random.nextGaussian(), random.nextDouble(), random.nextDouble(), ProcessMode.DYNAMIC, type);
      if (type != NeuronType.INPUT) {
        neuron.setKappa(1.8 * random.nextDouble() - 0.9);
      }
    }
  }

  private static Net randomNet(
      Random random, int inputs, Transferfunction transfer, SynapseMode mode, double weights) {
    Net net = emptyNet(random, inputs, transfer, mode);
    for (int t = inputs; t < net.size(); t++) {
      for (int s = 0; s < net.size(); s++) {
        if (net.getNeuron(s).getNeuronType() != NeuronType.READ_BUFFER && random.nextDouble() < 0.6) {
          addSynapse(net, random, s, t, weights);
        }
      }
    }
    return net;
  }

  /**
   * Adds synapses between about half of the pairs with the given types. Without a source type, any but read buffers;
   * without a target type, output and hidden neurons.
   */
  private static void connect(Net net, Random random, NeuronType source, NeuronType target) {
    for (int t = 0; t < net.size(); t++) {
      for (int s = 0; s < net.size(); s++) {
        NeuronType from = net.getNeuron(s).getNeuronType();
        NeuronType to = net.getNeuron(t).getNeuronType();
        boolean wanted =
            (source == null ? from != NeuronType.READ_BUFFER : from == source)
                && (target == null ? to == NeuronType.OUTPUT || to == NeuronType.HIDDEN : to == target);
        if (wanted && random.nextBoolean()) {
          addSynapse(net, random, s, t, 1);
        }
      }
    }
  }

  private static void addSynapse(Net net, Random random, int source, int target, double weight) {
    var synapse =
        net.addSynapse(
            net.getNeuron(source), net.getNeuron(target), weight * random.nextGaussian(), ProcessMode.DYNAMIC);
    synapse.setSynapseType(random.nextBoolean() ? SynapseType.EXCITATORY : SynapseType.INHIBITORY);
  }
}
