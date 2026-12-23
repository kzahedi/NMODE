package nmode.cholsey;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class NetworkTest {
  private static final NeuronGene INPUT = NeuronGene.of(NeuronType.INPUT);
  private static final NeuronGene OUTPUT = NeuronGene.of(NeuronType.OUTPUT);

  @Test
  void inputTakesEffectInTheSameStep() {
    var network = new Network(Genome.of(Transfer.TANH, List.of(INPUT, OUTPUT), List.of(SynapseGene.of(0, 1, 2))));
    double[] out = new double[1];
    network.step(new double[] {0.25}, out);
    assertArrayEquals(new double[] {Math.tanh(0.5)}, out, 1e-15);
  }

  @Test
  void valuesPassHiddenNeuronsOneStepLater() {
    var neurons = List.of(INPUT, OUTPUT, NeuronGene.of(NeuronType.HIDDEN));
    var network =
        new Network(Genome.of(Transfer.TANH, neurons, List.of(SynapseGene.of(0, 2, 1), SynapseGene.of(2, 1, 1))));
    double[] out = new double[1];
    network.step(new double[] {1}, out);
    assertEquals(0, out[0]);
    network.step(new double[] {0}, out);
    assertEquals(Math.tanh(Math.tanh(1)), out[0], 1e-15);
  }

  @Test
  void kappaKeepsPartOfTheActivation() {
    var network = new Network(Genome.of(Transfer.TANH, List.of(OUTPUT.withKappa(-0.5).withBias(1)), List.of()));
    network.step();
    network.step();
    network.step();
    assertEquals(0.75, network.activation(0));
  }

  @Test
  void kappaCanChangeWhileTheNetworkRuns() {
    var network = new Network(Genome.of(Transfer.TANH, List.of(OUTPUT.withKappa(1).withBias(1)), List.of()));
    network.step();
    network.setKappa(0, 0.5);
    assertEquals(0.5, network.kappa(0));
    network.step();
    assertEquals(1.5, network.activation(0));
    assertEquals(1, network.genome().neurons().getFirst().kappa());
    network.reset();
    assertEquals(1, network.kappa(0));
  }

  /** Bug 3: the old formula gives NaN above 709. */
  @ParameterizedTest
  @ValueSource(doubles = {21, 800, 1e300, Double.POSITIVE_INFINITY})
  void tanhStaysFinite(double x) {
    assertEquals(1, Transfer.TANH.apply(x));
    assertEquals(-1, Transfer.TANH.apply(-x));
  }

  @Test
  void limitOfTanhDoesNotChangeAnyResult() {
    for (double x = 20; x < 700; x += 0.37) {
      double a = Math.exp(x);
      double b = Math.exp(-x);
      assertEquals(1, (a - b) / (a + b), "at " + x);
    }
  }

  /** Bug 4: the old derivative of tanh is wrong. */
  @ParameterizedTest
  @EnumSource(Transfer.class)
  void derivativeMatchesTheSlope(Transfer transfer) {
    for (double x = -4; x <= 4; x += 0.25) {
      double slope = (transfer.apply(x + 1e-5) - transfer.apply(x - 1e-5)) / 2e-5;
      assertEquals(slope, transfer.derivative(x), 1e-9);
    }
  }

  @Test
  void changedWeightCountsFromTheNextStep() {
    Genome genome = Genome.of(Transfer.TANH, List.of(INPUT, OUTPUT), List.of(SynapseGene.of(0, 1, 2)));
    var network = new Network(genome);
    network.setWeight(0, -2);
    double[] out = new double[1];
    network.step(new double[] {0.25}, out);
    assertEquals(Math.tanh(-0.5), out[0], 1e-15);
    assertEquals(2, genome.synapses().getFirst().strength());
  }

  @Test
  void resetRestoresTheStart() {
    LearningRule rule = new Counter();
    NeuronGene neuron = OUTPUT.withLevels(0.5, 0.25).withBias(0.1);
    var genome =
        new Genome(Transfer.SIGMOID, SynapseMode.DYNAMIC, null, List.of(), List.of(neuron), List.of(
            SynapseGene.of(0, 0, 0)));
    var network = new Network(genome, rule);
    network.step();
    network.step();
    double first = network.activation(0);
    assertEquals(2.1, network.bias(0), 1e-15);
    network.reset();
    assertEquals(0.1, network.bias(0));
    assertEquals(0, network.output(0));
    network.step();
    network.step();
    assertEquals(first, network.activation(0));
  }

  @Test
  void ruleOfOneNetworkDoesNotAffectAnother() {
    var genome =
        new Genome(Transfer.TANH, SynapseMode.DYNAMIC, null, List.of(), List.of(OUTPUT.withLevels(1, 1)), List.of());
    var with = new Network(genome.withLearningRule("__Emtpy"));
    var without = new Network(genome);
    with.step();
    without.step();
    assertEquals(0, with.receptor(0));
    assertEquals(1, without.receptor(0));
  }

  @Test
  void mistakesAreReported() {
    Genome genome = Genome.of(Transfer.TANH, List.of(INPUT, OUTPUT), List.of());
    var unknown = assertThrows(IllegalArgumentException.class, () -> new Network(genome.withLearningRule("Hebb")));
    assertTrue(unknown.getMessage().contains("Hebb"));
    assertThrows(IllegalArgumentException.class, () -> new Network(genome).step(new double[2], new double[1]));
    assertThrows(
        IllegalArgumentException.class,
        () -> Genome.of(Transfer.TANH, List.of(INPUT), List.of(SynapseGene.of(0, 1, 1))));
    assertThrows(IllegalArgumentException.class, () -> INPUT.withBias(Double.NaN));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Genome(Transfer.TANH, SynapseMode.CONVENTIONAL, null, List.of(Double.NaN), List.of(), List.of()));
  }

  private static final class Counter implements LearningRule {
    @Override
    public String name() {
      return "counter";
    }

    @Override
    public void update(Learning neuron) {
      neuron.bias += 1;
    }
  }
}
