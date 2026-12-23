package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cholsey.LearningRuleClassLoader;
import cholsey.LearningRuleInterface;
import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.SynapseMode;
import cholsey.SynapseType;
import java.util.ArrayList;
import java.util.List;
import java.util.Vector;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the old code promises to a learning rule. The only rule in the repository ignores its arguments, so the data in
 * /reference/learning-rules cannot show this. The rule used here is made up for the test and is not part of ISEE.
 */
class LearningRuleContractTest {
  private static final int OUTPUT = 0;
  private static final int BIAS = 1;
  private static final int TRANSMITTER = 2;
  private static final int RECEPTOR = 3;

  private final Probe probe = new Probe();
  private Vector<Object> rules;
  private LearningRules.Selection selection;

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  @BeforeEach
  @SuppressWarnings("unchecked")
  void selectProbe() {
    // Every class with its own loader empties the shared list when it is first used, so use them before adding.
    new Net().addNeuron();
    int size = LearningRules.rules().size();
    rules = new LearningRuleClassLoader().getClasses();
    rules.add(probe);
    selection = new LearningRules.Selection(size);
  }

  @AfterEach
  void restore() {
    selection.close();
    rules.remove(probe);
  }

  @Test
  void theRuleGetsTenValuesInThisOrder() {
    Net net = net(SynapseMode.DYNAMIC);
    net.process();
    assertEquals(List.of(0.5, 0.1, 0.2, 0.3, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0), probe.calls.get(0));
  }

  @Test
  void itIsCalledForOutputAndHiddenNeuronsOnly() {
    Net net = net(SynapseMode.DYNAMIC);
    assertEquals(4, net.size());
    net.process();
    assertEquals(2, probe.calls.size());
  }

  @Test
  void itIsNotCalledForConventionalSynapses() {
    net(SynapseMode.CONVENTIONAL).process();
    assertEquals(0, probe.calls.size());
  }

  @Test
  void itRunsAfterAllActivationsAndBeforeAllOutputs() {
    Net net = net(SynapseMode.DYNAMIC);
    double[] expected = {activationAfterStep(net, 1), activationAfterStep(net, 3)};
    probe.action =
        values -> {
          assertEquals(expected[0], net.getNeuron(1).getActivation());
          assertEquals(expected[1], net.getNeuron(3).getActivation());
          assertEquals(0.5, net.getNeuron(1).getOutput());
          assertEquals(0.7, net.getNeuron(3).getOutput());
        };
    net.process();
    assertEquals(2, probe.calls.size());
  }

  private static double activationAfterStep(Net net, int index) {
    Net copy = net.copy();
    copy.getNeuron(index).updateActivation();
    return copy.getNeuron(index).getActivation();
  }

  @Test
  void onlyBiasTransmitterAndReceptorAreTakenBack() {
    Net net = net(SynapseMode.DYNAMIC);
    probe.action =
        values -> {
          for (int i = 0; i < values.size(); i++) {
            values.set(i, 100.0 + i);
          }
        };
    net.process();
    Neuron neuron = net.getNeuron(1);
    assertEquals(101, neuron.getBias());
    assertEquals(102, neuron.getTransmitterLevel());
    assertEquals(103, neuron.getReceptorLevel());
    assertEquals(net.getTransferfunction().calculate(neuron.getActivation()), neuron.getOutput());
    assertEquals(
        List.of(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
        List.of(
            neuron.getAlpha(), neuron.getBeta(), neuron.getGamma(), neuron.getDelta(), neuron.getMy(),
            neuron.getNy()));
  }

  /** Bias and levels changed in one step count from the next one on. */
  @Test
  void twoStepsWithAChangingRule() {
    Net net = net(SynapseMode.DYNAMIC);
    probe.action =
        v -> {
          v.set(BIAS, v.get(BIAS) + 0.01);
          v.set(TRANSMITTER, v.get(TRANSMITTER) + 0.1 * v.get(OUTPUT));
          v.set(RECEPTOR, v.get(RECEPTOR) * 0.9);
        };
    double[] output = {1.5, 0.5, 0.7}; // input, output neuron, hidden neuron
    double[] bias = {0.5, 0.1, -0.4};
    double[] transmitter = {1, 0.2, 0.6};
    double[] receptor = {0, 0.3, 0.8};
    for (int step = 0; step < 2; step++) {
      net.process();
      double a1 = bias[1] + receptor[1] * (transmitter[0] * output[0] - transmitter[2] * output[2]);
      double a2 = bias[2] + receptor[2] * (transmitter[0] * output[0] + transmitter[1] * output[1]);
      for (int i = 1; i < 3; i++) {
        bias[i] += 0.01;
        transmitter[i] += 0.1 * output[i];
        receptor[i] *= 0.9;
      }
      output[1] = Math.tanh(a1);
      output[2] = Math.tanh(a2);
      assertEquals(output[1], net.getNeuron(1).getOutput(), TestData.TOLERANCE);
      assertEquals(output[2], net.getNeuron(3).getOutput(), TestData.TOLERANCE);
      assertEquals(transmitter[2], net.getNeuron(3).getTransmitterLevel(), TestData.TOLERANCE);
      assertEquals(receptor[2], net.getNeuron(3).getReceptorLevel(), TestData.TOLERANCE);
    }
  }

  /** So a rule that keeps values in fields mixes up the neurons, and all networks of the program. */
  @Test
  void allNeuronsShareOneRuleObject() {
    var seen = new ArrayList<Integer>();
    int[] field = {0};
    probe.action = values -> seen.add(++field[0]);
    net(SynapseMode.DYNAMIC).process();
    net(SynapseMode.DYNAMIC).process();
    assertEquals(List.of(1, 2, 3, 4), seen);
  }

  /** Input 0, output 1, read buffer 2, hidden 3. */
  private static Net net(SynapseMode mode) {
    var net = new Net();
    net.setSynapseMode(mode);
    Neuron input = net.addNeuron(0.5, 0, 0, ProcessMode.DYNAMIC, NeuronType.INPUT);
    Neuron output = net.addNeuron(0.1, 0.2, 0.3, ProcessMode.DYNAMIC, NeuronType.OUTPUT);
    Neuron buffer = net.addNeuron(0, 0, 0, ProcessMode.DYNAMIC, NeuronType.READ_BUFFER);
    Neuron hidden = net.addNeuron(-0.4, 0.6, 0.8, ProcessMode.DYNAMIC, NeuronType.HIDDEN);
    output.setAlpha(1);
    output.setBeta(2);
    output.setGamma(3);
    output.setDelta(4);
    output.setMy(5);
    output.setNy(6);
    net.addSynapse(input, output, ProcessMode.DYNAMIC, SynapseType.EXCITATORY);
    net.addSynapse(hidden, output, ProcessMode.DYNAMIC, SynapseType.INHIBITORY);
    net.addSynapse(input, hidden, ProcessMode.DYNAMIC, SynapseType.EXCITATORY);
    net.addSynapse(output, hidden, ProcessMode.DYNAMIC, SynapseType.EXCITATORY);
    net.addSynapse(hidden, buffer, ProcessMode.DYNAMIC, SynapseType.EXCITATORY);
    net.setInputNeuronValue(0, 1);
    output.setOutput(0.5);
    hidden.setOutput(0.7);
    assertTrue(net.getNeuron(1) == output && net.getNeuron(2) == buffer && net.getNeuron(3) == hidden);
    return net;
  }

  private static final class Probe implements LearningRuleInterface {
    private final List<List<Double>> calls = new ArrayList<>();
    private Consumer<Vector<Double>> action = values -> {};

    @Override
    public String getName() {
      return "probe";
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void calculateLearningParameter(Vector values) {
      calls.add(List.copyOf((Vector<Double>) values));
      action.accept(values);
    }
  }
}
