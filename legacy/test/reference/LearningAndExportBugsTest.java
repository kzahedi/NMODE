package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import addon.netconverter.NetConverter;
import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import cholsey.SynapseMode;
import cholsey.SynapseType;
import cholsey.Transferfunction;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Vector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import util.io.EvoTaskXMLHandler;
import util.io.EvolutionSaxHandler;
import util.io.XMLHandler;
import util.misc.Functions;

/**
 * More bugs of the old code, found while recording learning rules and exports. As in {@link KnownBugsTest}, these tests
 * pass because the old code is wrong.
 */
class LearningAndExportBugsTest {

  @TempDir Path temp;

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  // Learning rules

  @Test
  void theOnlyRuleSwitchesAllDynamicSynapsesOff() {
    try (var empty = new LearningRules.Selection(0)) {
      Net net = dynamicNet();
      assertTrue(Networks.synapses(net).stream().allMatch(s -> s.strength() != 0));
      net.process();
      assertTrue(Networks.synapses(net).stream().allMatch(s -> s.strength() == 0));
    }
  }

  @Test
  void evolutionSelectsThatRuleForEverySynapseMode() {
    for (SynapseMode mode : SynapseMode.SYNAPSE_MODE_LIST) {
      try (var nothing = new LearningRules.Selection(-1)) {
        Old.population("p", 5, 1).setSynMode(mode);
        assertEquals(0, LearningRules.selected());
      }
    }
  }

  @Test
  void selectingARuleAfterwardsBreaksTheNetwork() {
    Net net;
    try (var nothing = new LearningRules.Selection(-1)) {
      net = dynamicNet();
      net.process();
    }
    try (var empty = new LearningRules.Selection(0)) {
      assertThrows(NullPointerException.class, net::process);
    }
  }

  @Test
  void unknownRuleInAFile() throws Exception {
    String xml = dynamicNet().toXML().replace("<Net ", "<Net LearningRule=\"not here\" ");
    try (var nothing = new LearningRules.Selection(-1)) {
      assertThrows(ArrayIndexOutOfBoundsException.class, () -> read(xml));
    }
    try (var empty = new LearningRules.Selection(0)) {
      read(xml);
      assertEquals(0, LearningRules.selected());
    }
  }

  /** The same file behaves differently, depending on which file was read before. */
  @Test
  void theRuleOfTheLastFileStaysActive() throws Exception {
    try (var nothing = new LearningRules.Selection(-1)) {
      String without = dynamicNet().toXML();
      String with = without.replace("<Net ", "<Net LearningRule=\"__Emtpy\" ");
      double[] output = new double[2];
      for (int i = 0; i < 2; i++) {
        Net net = read(without);
        net.setInputNeuronValue(0, 1);
        net.process();
        net.process();
        output[i] = net.getOutputNeuronValue(0);
        read(with);
      }
      assertNotEquals(output[0], output[1]);
    }
  }

  // Network

  @Test
  void biasOfReadBuffersIsAddedTwice() {
    var net = new Net();
    net.addNeuron(0.3, 0, 0, ProcessMode.DYNAMIC, NeuronType.READ_BUFFER);
    net.process();
    assertEquals(0.3, net.getNeuron(0).getActivation());
    assertEquals(0.6, net.getReadBufferNeuronValue(0));
  }

  @Test
  void resetSwitchesDynamicSynapsesOff() {
    try (var nothing = new LearningRules.Selection(-1)) {
      Net net = dynamicNet();
      net.reset();
      assertTrue(Networks.synapses(net).stream().allMatch(s -> s.strength() == 0));
    }
  }

  @Test
  void resetInitialActivitiesReturnsToTheFirstOnesOnly() {
    var net = new Net();
    net.addNeuron(NeuronType.OUTPUT);
    net.randomInitActivity();
    double first = net.getNeuron(0).getActivation();
    net.randomInitActivity();
    double second = net.getNeuron(0).getActivation();
    net.resetInitialActivities();
    assertNotEquals(second, net.getNeuron(0).getActivation());
    assertEquals(first, net.getNeuron(0).getActivation());
  }

  /** The editor changes types with setNeuronType. A copy then sorts the neurons by type, but not the synapses. */
  @Test
  void copyMixesUpSynapsesAfterAChangeOfType() {
    var net = new Net();
    net.addNeuron(NeuronType.OUTPUT);
    Neuron hidden = net.addNeuron(1, 0, 0, ProcessMode.DYNAMIC, NeuronType.HIDDEN);
    Neuron changed = net.addNeuron(2, 0, 0, ProcessMode.DYNAMIC, NeuronType.HIDDEN);
    net.addSynapse(hidden, hidden, 5);
    net.setNeuronType(changed, NeuronType.OUTPUT);
    Synapse copied = Networks.synapses(net.copy()).getFirst();
    assertEquals(1, hidden.getBias());
    assertEquals(2, copied.getSource().getBias());
    assertEquals(2, copied.getDestination().getBias());
  }

  @Test
  void copyLosesTheProperties() {
    var net = new Net();
    net.setProperties(new Vector<>(List.of(1.5)));
    assertEquals(0, net.copy().getProperties().size());
  }

  /** The network editor uses setContent to undo. */
  @Test
  void undoTurnsExcitatoryIntoInhibitorySynapses() {
    Net net = dynamicNet();
    net.getNeuron(1).setMy(0.7);
    var restored = new Net();
    restored.setContent(net);
    double[] before = Networks.synapses(net).stream().mapToDouble(Synapse::strength).toArray();
    double[] after = Networks.synapses(restored).stream().mapToDouble(Synapse::strength).toArray();
    assertTrue(before[0] > 0);
    assertEquals(-before[0], after[0]);
    assertEquals(0.015, restored.getNeuron(1).getMy());
  }

  // Files

  @Test
  void levelsAreWrittenOnlyIfBothArePositive() throws Exception {
    Net net = dynamicNet();
    net.getNeuron(1).setTransmitterLevel(0.5);
    net.getNeuron(1).setReceptorLevel(-0.5);
    Net read = read(net.toXML());
    assertEquals(0, read.getNeuron(1).getTransmitterLevel());
    assertEquals(0, read.getNeuron(1).getReceptorLevel());
  }

  /** This reader is the one Hinton uses for the networks it gets from EvoSun. */
  @Test
  void myNyAndDaleModeAreNotRead() throws Exception {
    Net net = dynamicNet();
    net.getNeuron(1).setMy(0.7);
    net.getNeuron(1).setNy(0.8);
    net.getNeuron(1).setDaleMode(Neuron.NEURON_DALE_EXCITATORY);
    String xml = net.toXML();
    assertTrue(xml.contains("My=\"0.7\"") && xml.contains("Ny=\"0.8\"") && xml.contains("DaleMode=\"excitatory\""));
    Neuron read = read(xml).getNeuron(1);
    assertEquals(0.015, read.getMy());
    assertEquals(0.015, read.getNy());
    assertEquals(Neuron.NEURON_DALE_UNDEFINED, read.getDaleMode());
  }

  /** This reader is the one EvoSun starts from when it continues an evolution. */
  @Test
  void continuingAnEvolutionLosesTheRuleAndParameters() throws Exception {
    try (var nothing = new LearningRules.Selection(-1)) {
      Net net = dynamicNet();
      net.getNeuron(1).setAlpha(0.6);
      net.getNeuron(1).setMy(0.7);
      net.getNeuron(1).setNy(0.8);
      net.getNeuron(1).setKappa(0.9);
      net.getNeuron(1).setDaleMode(Neuron.NEURON_DALE_EXCITATORY);
      Path file = temp.resolve("evolution.xml");
      try (var empty = new LearningRules.Selection(0)) {
        assertTrue(new EvoTaskXMLHandler().writeNetToFile(net, file.toString(), "test"));
      }
      assertTrue(Files.readString(file).contains("LearningRule=\"__Emtpy\""));
      Neuron read = new EvolutionSaxHandler().readNet(file.toString(), 0, 0, 0).getNeuron(1);
      assertEquals(-1, LearningRules.selected());
      assertEquals(0.6, read.getAlpha());
      assertEquals(0.015, read.getMy());
      assertEquals(0.015, read.getNy());
      assertEquals(0, read.getKappa());
      assertEquals(Neuron.NEURON_DALE_UNDEFINED, read.getDaleMode());
    }
  }

  @Test
  void neuronsThatAreNotSortedByTypeAreMixedUp() throws Exception {
    String xml =
        """
        <Net Transferfunction="tanh" SynapseMode="conventional">
          <Neuron Bias="1" Layer="hidden" Process="dynamic">
            <Synapse Source="0" Strength="5" Process="dynamic"/>
          </Neuron>
          <Neuron Bias="2" Layer="output" Process="dynamic">
          </Neuron>
        </Net>""";
    Synapse synapse = Networks.synapses(read(xml)).getFirst();
    assertEquals(2, synapse.getDestination().getBias());
  }

  /** The grammar calls SynapseType optional, and dtd/Net.dtd does not know it. */
  @Test
  void evolutionFileWithoutSynapseTypeCannotBeRead() throws Exception {
    Csv.Row row =
        Csv.read(TestData.folder("files").resolve("evolution.csv")).stream()
            .filter(r -> r.integer("synapses") > 0)
            .findFirst()
            .orElseThrow();
    String all = Files.readString(TestData.folder("files").resolve("evolution.xml"));
    Path file = temp.resolve("evolution.xml");
    Files.writeString(file, all);
    assertNotNull(readFromEvolution(file, row));
    Files.writeString(file, all.replaceAll(" SynapseType=\"\\w+\"", ""));
    assertThrows(NullPointerException.class, () -> readFromEvolution(file, row));
  }

  private static Net readFromEvolution(Path file, Csv.Row row) {
    return new EvoTaskXMLHandler()
        .readNetFromFile(
            file.toString(), row.integer("generation"), row.integer("population"), row.integer("index"));
  }

  @Test
  void theGrammarDoesNotKnowKappa() {
    var net = new Net();
    net.addNeuron(NeuronType.OUTPUT).setKappa(0.5);
    assertTrue(net.toXML().contains("Kappa"));
    assertFalse(net.getXMLGrammar().contains("Kappa"));
  }

  // Exports

  /** (tanh(x) + 1) / 2 is the sigmoid of 2x. */
  @Test
  void cCodeUsesASteeperSigmoid() throws Exception {
    assertTrue(cCode("net-001").contains("return (tanh(val)+1.0)/2.0; // using standard sigmoid"));
    double x = 1;
    assertEquals(Functions.sigmoid(2 * x), (Math.tanh(x) + 1) / 2, 1e-15);
    assertEquals(0.15, (Math.tanh(x) + 1) / 2 - Functions.sigmoid(x), 1e-3);
  }

  @Test
  void cCodeIgnoresKappa() throws Exception {
    Net net = NetworkReferenceTest.build(TestData.folder("networks").resolve("net-000"));
    net.setKappa(0.77);
    Path file = temp.resolve("kappa.c");
    Exports.export(net, NetConverter.STYLE_STANDARD_C, file);
    assertEquals(cCode("net-000"), Files.readString(file));
  }

  /** The code writes the bias of an input neuron into the matrix, but never uses that row. */
  @Test
  void cCodeIgnoresTheBiasOfInputs() throws Exception {
    Net net = NetworkReferenceTest.build(TestData.folder("networks").resolve("net-000"));
    int inputs = net.getInputNeurons().size();
    assertNotEquals(0, net.getNeuron(0).getBias());
    String code = cCode("net-000");
    assertTrue(code.contains("  nOutput1[nr] = value;"));
    assertTrue(code.contains("for (ni=" + inputs + "; ni<" + net.size() + "; ni++)"));
  }

  @Test
  void cCodeDoesNotIncludeTheMathHeader() throws Exception {
    List<String> lines = cCode("net-000").lines().filter(l -> l.contains("#include")).toList();
    assertEquals(List.of("//#include <math.h>"), lines);
  }

  /** There are edges to the read buffer, but no node for it. */
  @Test
  void gmlHasNoNodeForReadBuffers() throws Exception {
    Net net = NetworkReferenceTest.build(TestData.folder("networks").resolve("net-004"));
    int buffer = net.getReadBufferNeurons().neuron(0).id();
    String gml = Files.readString(TestData.folder("exports").resolve("net-004.gml"));
    assertTrue(gml.contains("    target " + buffer + "\n"));
    assertFalse(gml.contains("    id " + buffer + "\n"));
  }

  private static String cCode(String name) throws Exception {
    return Files.readString(TestData.folder("exports").resolve(name + ".c"));
  }

  private static Net read(String xml) throws Exception {
    return new XMLHandler()
        .readNetFromInputStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
  }

  /** Input 0 and output 1, with an excitatory synapse and an inhibitory one from the output to itself. */
  private static Net dynamicNet() {
    var net = new Net();
    net.setTransferfunction(Transferfunction.TANH);
    net.setSynapseMode(SynapseMode.DYNAMIC);
    Neuron input = net.addNeuron(NeuronType.INPUT);
    Neuron output = net.addNeuron(0.1, 0.5, 0.8, ProcessMode.DYNAMIC, NeuronType.OUTPUT);
    net.addSynapse(input, output, ProcessMode.DYNAMIC, SynapseType.EXCITATORY);
    net.addSynapse(output, output, ProcessMode.DYNAMIC, SynapseType.INHIBITORY);
    return net;
  }
}
