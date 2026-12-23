package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import isee.cholsey.DaleMode;
import isee.cholsey.Genome;
import isee.cholsey.NeuronGene;
import isee.cholsey.SynapseGene;
import isee.reading.OldXml;
import java.io.ByteArrayInputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Vector;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import util.io.EvoTaskXMLHandler;
import util.io.XMLHandler;

/** The old code writes networks, the new one reads them. */
class NewReaderTest {
  private static final int NETWORKS = 200;

  private static PrintStream out;

  @TempDir Path folder;

  @BeforeAll
  static void silence() {
    out = Old.silence();
  }

  @AfterAll
  static void restore() {
    System.setOut(out);
  }

  @Test
  void readsWhatTheOldCodeWrites() throws Exception {
    Path file = folder.resolve("evolution.xml");
    for (int n = 0; n < NETWORKS; n++) {
      Net old = randomNet(n);
      Genome expected = written(old, null);
      assertEquals(expected, OldXml.readNetwork(old.toXML()), "network " + n);

      new EvoTaskXMLHandler().writeNetToFile(old, file.toString(), "a comment");
      try (var individuals = OldXml.individuals(file)) {
        assertEquals(List.of(expected), individuals.map(i -> i.genome()).toList(), "file " + n);
      }
    }
  }

  @Test
  void readsTheLearningRule() {
    try (var selected = new LearningRules.Selection(0)) {
      Net old = randomNet(2);
      String name = LearningRules.rules().getFirst().getName();
      assertEquals(written(old, name), OldXml.readNetwork(old.toXML()));
    }
  }

  /** Bug 23: the old editor can change the type of a neuron, and then the old readers connect other neurons. */
  @Test
  void neuronsThatAreNotSortedKeepTheirSynapses() {
    for (int n = 0; n < NETWORKS; n++) {
      Net old = randomNet(n);
      old.setNeuronType(old.getNeuron(0), NeuronType.HIDDEN);
      Genome expected = written(old, null);
      assertEquals(expected, OldXml.readNetwork(old.toXML()), "network " + n);
      assertNotEquals(types(expected), types(NewNetworkTest.genome(readByHinton(old.toXML()))));
    }
  }

  /** Optional attributes that are missing mean the same as for the old Hinton. */
  @Test
  void missingAttributesMeanTheSameAsBefore() {
    String optional =
        " (TransmitterLevel|ReceptorLevel|Alpha|Beta|Gamma|Delta|My|Ny|Kappa|DaleMode|SynapseType)=\"[^\"]*\"";
    for (int n = 0; n < NETWORKS; n++) {
      Net old = randomNet(n);
      for (int i = 0; i < old.size(); i++) {
        old.getNeuron(i).setProcessMode(ProcessMode.DYNAMIC);
      }
      for (Synapse s : Networks.synapses(old)) {
        s.setProcessMode(ProcessMode.DYNAMIC);
      }
      String xml = old.toXML().replaceAll(optional, "");
      Genome genome = OldXml.readNetwork(xml);
      // NewNetworkTest.genome leaves the properties out.
      assertEquals(
          NewNetworkTest.genome(readByHinton(xml)),
          new Genome(
              genome.transfer(), genome.synapseMode(), genome.learningRule(), List.of(), genome.neurons(),
              genome.synapses()),
          "network " + n);
    }
  }

  private static List<isee.cholsey.NeuronType> types(Genome genome) {
    return genome.neurons().stream().map(NeuronGene::type).toList();
  }

  private static Net readByHinton(String xml) {
    return new XMLHandler().readNetFromInputStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
  }

  private static Net randomNet(int n) {
    var random = new Random(90_000 + n);
    Net net = NewNetworkTest.randomNet(random, n);
    for (int i = 0; i < net.size(); i++) {
      net.getNeuron(i).setProcessMode(ProcessMode.LIST[random.nextInt(3)]);
      net.getNeuron(i).setDaleMode(random.nextInt(3));
    }
    for (Synapse s : Networks.synapses(net)) {
      s.setProcessMode(ProcessMode.LIST[random.nextInt(3)]);
    }
    var properties = new Vector<Double>();
    random.doubles(random.nextInt(4), -1, 1).forEach(properties::add);
    net.setProperties(properties);
    return net;
  }

  /** The network without what the old code does not write. */
  private static Genome written(Net old, String rule) {
    Genome complete = NewNetworkTest.genome(old);
    var neurons = new ArrayList<NeuronGene>();
    for (int i = 0; i < old.size(); i++) {
      Neuron o = old.getNeuron(i);
      NeuronGene n = complete.neurons().get(i);
      // Bug 21: both levels or none.
      boolean levels = o.getTransmitterLevel() > 0 && o.getReceptorLevel() > 0;
      neurons.add(
          // Bug 2: no negative kappa.
          n.withKappa(Math.max(0, n.kappa()))
              .withLevels(levels ? n.transmitter() : 0, levels ? n.receptor() : 0)
              .withProcess(process(o.getProcessMode()))
              .withDale(
                  switch (o.getDaleMode()) {
                    case Neuron.NEURON_DALE_INHIBITORY -> DaleMode.INHIBITORY;
                    case Neuron.NEURON_DALE_EXCITATORY -> DaleMode.EXCITATORY;
                    default -> DaleMode.UNDEFINED;
                  }));
    }
    var synapses = new ArrayList<SynapseGene>();
    List<Synapse> all = Networks.synapses(old);
    for (int i = 0; i < all.size(); i++) {
      // For dynamic synapses this is the present weight.
      Synapse o = all.get(i);
      synapses.add(complete.synapses().get(i).withStrength(o.strength()).withProcess(process(o.getProcessMode())));
    }
    var properties = new ArrayList<Double>();
    for (Object value : old.getProperties()) {
      properties.add((Double) value);
    }
    return new Genome(complete.transfer(), complete.synapseMode(), rule, properties, neurons, synapses);
  }

  private static isee.cholsey.ProcessMode process(ProcessMode mode) {
    return isee.cholsey.ProcessMode.valueOf(mode.toXML().toUpperCase());
  }
}
