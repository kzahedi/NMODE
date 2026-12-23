package nmode.brightwell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.List;
import org.junit.jupiter.api.Test;

class LiapunovTest {
  @Test
  void steadyStateHasTheLogarithmOfItsSlope() {
    double a = Examples.root(x -> 2 * Math.tanh(x) - x, 0.1, 5);
    double expected = Math.log(2 * (1 - Math.tanh(a) * Math.tanh(a)));
    assertTrue(expected < 0);
    Setup setup = Setup.of(Examples.single(Transfer.TANH, 2, 0)).withStart(0, 1);
    assertEquals(expected, Liapunov.calculate(setup, 500, 100)[0], 1e-12);
  }

  /** At the period doubling the exponent touches 0 from below. */
  @Test
  void exponentIsZeroWhereTheBehaviourChanges() {
    var axis = new Axis(new Parameter.Weight(0), -1.5, -0.5, 101);
    Setup setup = Setup.of(Examples.single(Transfer.TANH, 1, 0)).withStart(0, 0.3);
    Liapunov result = Liapunov.calculate(setup, axis, Sweep.RESTART, 5000, 1000, Monitor.NONE);
    for (int c = 0; c < 101; c++) {
      double e = result.exponents()[c][0];
      assertEquals(c == 50, e > -0.001, "weight " + axis.value(c) + ": " + e);
    }
  }

  /** The case that F. Pasemann describes: chaotic for a bias of neuron 1 near -2.6, a steady state for large ones. */
  @Test
  void chaosHasAPositiveExponent() {
    Setup chaos = Setup.of(Examples.chaos(-2.6)).withStart(0, 0.1);
    double[] e = Liapunov.calculate(chaos, 1000, 100_000);
    assertTrue(e[0] > 0.05, "largest: " + e[0]);
    assertTrue(e[1] < 0);

    // The largest exponent is also the speed at which two real runs move apart.
    var one = new Network(chaos.genome());
    var two = new Network(chaos.genome());
    double sum = 0;
    double small = 1e-8;
    one.setActivation(0, 0.1);
    one.setActivation(1, 0);
    for (int t = 0; t < 1000; t++) {
      one.step();
    }
    double dx = small;
    double dy = 0;
    for (int t = 0; t < 100_000; t++) {
      two.setActivation(0, one.activation(0) + dx);
      two.setActivation(1, one.activation(1) + dy);
      one.step();
      two.step();
      dx = two.activation(0) - one.activation(0);
      dy = two.activation(1) - one.activation(1);
      double distance = Math.hypot(dx, dy);
      sum += Math.log(distance / small);
      dx *= small / distance;
      dy *= small / distance;
    }
    assertEquals(sum / 100_000, e[0], 0.002);

    assertTrue(Liapunov.calculate(Setup.of(Examples.chaos(8)), 1000, 1000)[0] < 0);
  }

  /** The sum of all exponents is the average logarithm of the change of volume, which is the determinant. */
  @Test
  void sumIsTheChangeOfVolume() {
    Genome genome = Examples.chaos(-2.6);
    double sum = 0;
    var network = new Network(genome);
    network.setActivation(0, 0);
    network.setActivation(1, 0);
    for (int t = 0; t < 1000; t++) {
      double d1 = Transfer.SIGMOID.derivative(network.activation(0));
      double d2 = Transfer.SIGMOID.derivative(network.activation(1));
      sum += Math.log(Math.abs(6 * d2 * -6 * d1));
      network.step();
    }
    double[] e = Liapunov.calculate(Setup.of(genome), 0, 1000);
    assertEquals(sum / 1000, e[0] + e[1], 1e-9);
  }

  @Test
  void inputsHaveNoExponentAndReadBuffersPassEverything() {
    var neurons =
        List.of(
            NeuronGene.of(NeuronType.INPUT),
            NeuronGene.of(NeuronType.OUTPUT).withKappa(0.5),
            NeuronGene.of(NeuronType.READ_BUFFER).withBias(0.2));
    // From the read buffer to itself with weight 0.8. The slope of its output is 1, whatever its activation.
    var synapses = List.of(SynapseGene.of(0, 1, 2), SynapseGene.of(0, 2, 1), SynapseGene.of(2, 2, 0.8));
    Setup setup = Setup.of(Genome.of(Transfer.TANH, neurons, synapses)).withInputs(0.7);
    double[] e = Liapunov.calculate(setup, 10, 50);
    assertEquals(2, e.length);
    assertEquals(Math.log(0.8), e[0], 1e-12);
    assertEquals(Math.log(0.5), e[1], 1e-12);
  }

  /** Neuron 1 gets the same signal as neuron 0, so one direction is lost in every step. */
  @Test
  void lostDirectionsDoNotSpoilTheOthers() {
    NeuronGene n = NeuronGene.of(NeuronType.OUTPUT);
    var synapses =
        List.of(
            SynapseGene.of(0, 0, 1.5), SynapseGene.of(0, 1, 1.5), SynapseGene.of(1, 0, 0.5), SynapseGene.of(1, 1, 0.5));
    Setup setup = Setup.of(Genome.of(Transfer.TANH, List.of(n, n), synapses)).withStart(0, 1);
    double a = Examples.root(x -> 2 * Math.tanh(x) - x, 0.1, 5);
    // The first step still depends on the first directions, so the average is not exact.
    double[] e = Liapunov.calculate(setup, 200, 1000);
    assertEquals(Math.log(2 * (1 - Math.tanh(a) * Math.tanh(a))), e[0], 1e-3);
    assertEquals(Math.log(1e-9), e[1], 0.03);
  }
}
