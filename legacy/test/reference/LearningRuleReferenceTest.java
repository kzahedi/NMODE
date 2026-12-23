package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static reference.TestData.TOLERANCE;
import static reference.TestData.assertClose;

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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import util.io.XMLHandler;

class LearningRuleReferenceTest {

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  static List<Path> networks() throws IOException {
    var all = new ArrayList<Path>();
    for (Csv.Row row : Csv.read(root().resolve("rules.csv"))) {
      try (var folders = Files.list(root().resolve(row.text("rule")))) {
        folders.filter(Files::isDirectory).sorted().forEach(all::add);
      }
    }
    return all;
  }

  private static Path root() {
    return TestData.folder("learning-rules");
  }

  @Test
  void everyRuleIsRecorded() throws Exception {
    List<LearningRuleInterface> rules = LearningRules.rules();
    List<Csv.Row> rows = Csv.read(root().resolve("rules.csv"));
    assertEquals(rules.size(), rows.size());
    for (int i = 0; i < rows.size(); i++) {
      assertEquals(rules.get(i).getClass().getSimpleName(), rows.get(i).text("rule"));
      assertEquals(rules.get(i).getName(), rows.get(i).text("name"));
    }
    assertEquals(rules.size() * LearningRules.COUNT, networks().size());
  }

  @ParameterizedTest
  @MethodSource("networks")
  void everyStepIsReproduced(Path folder) throws Exception {
    try (var selected = select(folder)) {
      Net net = build(folder);
      List<Csv.Row> steps = steps(folder);
      for (int t = 0; t < steps.size(); t++) {
        if (steps.get(t).integer("step") == 0) {
          continue;
        }
        Csv.Row before = steps.get(t - 1);
        Csv.Row after = steps.get(t);
        for (int i = 0; i < net.size(); i++) {
          Neuron neuron = net.getNeuron(i);
          if (neuron.getNeuronType() == NeuronType.INPUT) {
            neuron.setActivation(after.number("activation" + i));
          } else {
            neuron.setActivation(before.number("activation" + i));
            neuron.setOutput(before.number("output" + i));
            neuron.setBias(before.number("bias" + i));
            neuron.setTransmitterLevel(before.number("transmitter" + i));
            neuron.setReceptorLevel(before.number("receptor" + i));
          }
        }
        net.process();
        for (int i = 0; i < net.size(); i++) {
          Neuron n = net.getNeuron(i);
          String where = "row " + t + " neuron " + i;
          assertClose(after.number("activation" + i), n.getActivation(), TOLERANCE, where);
          assertClose(after.number("output" + i), n.getOutput(), TOLERANCE, where);
          assertClose(after.number("bias" + i), n.getBias(), TOLERANCE, where);
          assertClose(after.number("transmitter" + i), n.getTransmitterLevel(), TOLERANCE, where);
          assertClose(after.number("receptor" + i), n.getReceptorLevel(), TOLERANCE, where);
        }
      }
    }
  }

  /** The formulas as documented in {@link LearningRules}, without the old code: the files hold all that is needed. */
  @ParameterizedTest
  @MethodSource("networks")
  void theDocumentedFormulasGiveTheSame(Path folder) throws Exception {
    assertEquals("Empty", folder.getParent().getFileName().toString(), "add the formula of the new rule");
    List<Csv.Row> neurons = Csv.read(folder.resolve("neurons.csv"));
    List<Csv.Row> synapses = Csv.read(folder.resolve("synapses.csv"));
    List<Csv.Row> steps = steps(folder);
    for (int t = 0; t < steps.size(); t++) {
      if (steps.get(t).integer("step") == 0) {
        continue;
      }
      Csv.Row before = steps.get(t - 1);
      Csv.Row after = steps.get(t);
      for (int i = 0; i < neurons.size(); i++) {
        String type = neurons.get(i).text("type");
        String where = "row " + t + " neuron " + i;
        double bias = before.number("bias" + i);
        if (type.equals("input")) {
          assertClose(after.number("activation" + i) + bias, after.number("output" + i), TOLERANCE, where);
          continue;
        }
        double activation = neurons.get(i).number("kappa") * before.number("activation" + i) + bias;
        for (Csv.Row s : synapses) {
          if (s.integer("target") == i) {
            int source = s.integer("source");
            boolean input = neurons.get(source).text("type").equals("input");
            double sign = s.text("type").equals("excitatory") ? 1 : -1;
            // Inputs are set before the step, so their new output counts.
            double output = (input ? after : before).number("output" + source);
            double weight = before.number("transmitter" + source) * before.number("receptor" + i) * sign;
            activation += weight * output;
          }
        }
        assertClose(activation, after.number("activation" + i), TOLERANCE, where);
        assertEquals(bias, after.number("bias" + i), where);
        if (type.equals("read-buffer")) {
          // The bias is added twice, and there is no transfer function.
          assertClose(activation + bias, after.number("output" + i), TOLERANCE, where);
          continue;
        }
        double output =
            neurons.get(i).text("transfer").equals("tanh") ? Math.tanh(activation) : 1 / (1 + Math.exp(-activation));
        assertClose(output, after.number("output" + i), TOLERANCE, where);
        assertEquals(0, after.number("transmitter" + i), where);
        assertEquals(0, after.number("receptor" + i), where);
      }
    }
  }

  @ParameterizedTest
  @MethodSource("networks")
  void xmlHoldsTheRuleAndItsParameters(Path folder) throws Exception {
    try (var nothing = new LearningRules.Selection(-1)) {
      Net expected = build(folder);
      Net actual;
      try (var in = Files.newInputStream(folder.resolve("network.xml"))) {
        actual = new XMLHandler().readNetFromInputStream(in);
      }
      assertEquals(ruleIndex(folder), LearningRules.selected());
      assertEquals(SynapseMode.DYNAMIC, actual.getSynapseMode());
      assertEquals(expected.size(), actual.size());
      for (int i = 0; i < expected.size(); i++) {
        Neuron e = expected.getNeuron(i);
        Neuron a = actual.getNeuron(i);
        assertEquals(e.getTransmitterLevel(), a.getTransmitterLevel());
        assertEquals(e.getReceptorLevel(), a.getReceptorLevel());
        assertEquals(e.getAlpha(), a.getAlpha());
        assertEquals(e.getBeta(), a.getBeta());
        assertEquals(e.getGamma(), a.getGamma());
        assertEquals(e.getDelta(), a.getDelta());
        // My and Ny are in the file, but this reader ignores them, see LearningAndExportBugsTest.
      }
      List<Synapse> e = Networks.synapses(expected);
      List<Synapse> a = Networks.synapses(actual);
      assertEquals(e.size(), a.size());
      for (int i = 0; i < e.size(); i++) {
        assertEquals(e.get(i).type(), a.get(i).type());
        assertEquals(e.get(i).strength(), a.get(i).strength());
      }
    }
  }

  private static List<Csv.Row> steps(Path folder) throws IOException {
    List<Csv.Row> steps = Csv.read(folder.resolve("steps.csv"));
    assertEquals(LearningRules.RUNS * (LearningRules.STEPS + 1), steps.size());
    return steps;
  }

  private static int ruleIndex(Path folder) {
    String rule = folder.getParent().getFileName().toString();
    List<LearningRuleInterface> rules = LearningRules.rules();
    for (int i = 0; i < rules.size(); i++) {
      if (rules.get(i).getClass().getSimpleName().equals(rule)) {
        return i;
      }
    }
    throw new IllegalArgumentException("no rule " + rule);
  }

  private static LearningRules.Selection select(Path folder) {
    return new LearningRules.Selection(ruleIndex(folder));
  }

  private static Net build(Path folder) throws IOException {
    var net = new Net();
    List<Csv.Row> neurons = Csv.read(folder.resolve("neurons.csv"));
    net.setSynapseMode(SynapseMode.DYNAMIC);
    boolean tanh = neurons.getFirst().text("transfer").equals(Transferfunction.TANH.toXML());
    net.setTransferfunction(tanh ? Transferfunction.TANH : Transferfunction.SIGM);
    for (Csv.Row row : neurons) {
      assertEquals(SynapseMode.DYNAMIC.toXML(), row.text("synapseMode"));
      NeuronType type =
          List.of(NeuronType.LIST).stream().filter(t -> t.toXML().equals(row.text("type"))).findFirst().orElseThrow();
      Neuron neuron =
          net.addNeuron(
              row.number("bias"), row.number("transmitter"), row.number("receptor"), ProcessMode.DYNAMIC, type);
      neuron.setKappa(row.number("kappa"));
      neuron.setAlpha(row.number("alpha"));
      neuron.setBeta(row.number("beta"));
      neuron.setGamma(row.number("gamma"));
      neuron.setDelta(row.number("delta"));
      neuron.setMy(row.number("my"));
      neuron.setNy(row.number("ny"));
      assertEquals(row.integer("neuron"), neuron.id());
    }
    for (Csv.Row row : Csv.read(folder.resolve("synapses.csv"))) {
      Synapse synapse =
          net.addSynapse(
              net.getNeuron(row.integer("source")),
              net.getNeuron(row.integer("target")),
              row.number("strength"),
              ProcessMode.DYNAMIC);
      boolean excitatory = row.text("type").equals(SynapseType.EXCITATORY.toXML());
      synapse.setSynapseType(excitatory ? SynapseType.EXCITATORY : SynapseType.INHIBITORY);
      assertEquals(row.number("effective"), synapse.strength());
    }
    return net;
  }
}
