package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static reference.TestData.TOLERANCE;
import static reference.TestData.assertClose;

import cholsey.Net;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import cholsey.SynapseMode;
import cholsey.SynapseType;
import cholsey.Transferfunction;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import util.io.XMLHandler;

class NetworkReferenceTest {

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  static List<Path> networks() throws Exception {
    return TestData.networks();
  }

  @Test
  void allNetworksAreThere() throws Exception {
    assertEquals(Networks.COUNT, networks().size());
  }

  @ParameterizedTest
  @MethodSource("networks")
  void everyStepIsReproduced(Path folder) throws Exception {
    Net net = build(folder);
    List<Csv.Row> steps = Csv.read(folder.resolve("steps.csv"));
    assertEquals(Networks.STEPS + 1, steps.size());
    for (int t = 1; t < steps.size(); t++) {
      for (int i = 0; i < net.size(); i++) {
        if (net.getNeuron(i).getNeuronType() == NeuronType.INPUT) {
          // Sets the output of the input neuron too, so the others see the new input in the same step.
          net.getNeuron(i).setActivation(steps.get(t).number("activation" + i));
        } else {
          net.getNeuron(i).setActivation(steps.get(t - 1).number("activation" + i));
          net.getNeuron(i).setOutput(steps.get(t - 1).number("output" + i));
        }
      }
      net.process();
      for (int i = 0; i < net.size(); i++) {
        String where = "step " + t + " neuron " + i;
        assertClose(steps.get(t).number("activation" + i), net.getNeuron(i).getActivation(), TOLERANCE, where);
        assertClose(steps.get(t).number("output" + i), net.getNeuron(i).getOutput(), TOLERANCE, where);
      }
    }
  }

  @ParameterizedTest
  @MethodSource("networks")
  void xmlHoldsTheSameNetworkExceptNegativeKappa(Path folder) throws Exception {
    Net expected = build(folder);
    Net actual;
    try (var in = java.nio.file.Files.newInputStream(folder.resolve("network.xml"))) {
      actual = new XMLHandler().readNetFromInputStream(in);
    }
    assertEquals(expected.size(), actual.size());
    assertEquals(expected.getSynapseMode(), actual.getSynapseMode());
    assertEquals(expected.getTransferfunction(), actual.getTransferfunction());
    for (int i = 0; i < expected.size(); i++) {
      assertEquals(expected.getNeuron(i).getNeuronType(), actual.getNeuron(i).getNeuronType());
      assertEquals(expected.getNeuron(i).getBias(), actual.getNeuron(i).getBias());
      assertEquals(Math.max(0, expected.getNeuron(i).getKappa()), actual.getNeuron(i).getKappa());
    }
    List<Synapse> e = Networks.synapses(expected);
    List<Synapse> a = Networks.synapses(actual);
    assertEquals(e.size(), a.size());
    for (int i = 0; i < e.size(); i++) {
      assertEquals(e.get(i).getSource().id(), a.get(i).getSource().id());
      assertEquals(e.get(i).getDestination().id(), a.get(i).getDestination().id());
      assertEquals(e.get(i).strength(), a.get(i).strength());
    }
  }

  static Net build(Path folder) throws Exception {
    var net = new Net();
    List<Csv.Row> neurons = Csv.read(folder.resolve("neurons.csv"));
    boolean dynamic = neurons.getFirst().text("synapseMode").equals(SynapseMode.DYNAMIC.toXML());
    net.setSynapseMode(dynamic ? SynapseMode.DYNAMIC : SynapseMode.CONVENTIONAL);
    boolean tanh = neurons.getFirst().text("transfer").equals(Transferfunction.TANH.toXML());
    net.setTransferfunction(tanh ? Transferfunction.TANH : Transferfunction.SIGM);
    for (Csv.Row row : neurons) {
      NeuronType type =
          List.of(NeuronType.LIST).stream().filter(t -> t.toXML().equals(row.text("type"))).findFirst().orElseThrow();
      var neuron =
          net.addNeuron(
              row.number("bias"), row.number("transmitter"), row.number("receptor"), ProcessMode.DYNAMIC, type);
      neuron.setKappa(row.number("kappa"));
      assertEquals(row.integer("neuron"), neuron.id());
    }
    for (Csv.Row row : Csv.read(folder.resolve("synapses.csv"))) {
      Synapse synapse =
          net.addSynapse(
              net.getNeuron(row.integer("source")),
              net.getNeuron(row.integer("target")),
              row.number("strength"),
              ProcessMode.DYNAMIC);
      if (row.text("type").equals(SynapseType.EXCITATORY.toXML())) {
        synapse.setSynapseType(SynapseType.EXCITATORY);
      }
      assertEquals(row.number("effective"), synapse.strength());
    }
    return net;
  }
}
