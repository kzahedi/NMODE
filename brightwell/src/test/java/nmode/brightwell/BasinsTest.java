package nmode.brightwell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class BasinsTest {
  private static final Parameter FIRST = new Parameter.Activation(0);
  private static final Parameter SECOND = new Parameter.Activation(1);

  /** Two neurons that do not know each other: four corners, and each one is a rectangle. */
  @Test
  void independentNeuronsGiveFourRectangles() {
    NeuronGene n = NeuronGene.of(NeuronType.OUTPUT);
    Genome genome = Genome.of(Transfer.TANH, List.of(n, n), List.of(SynapseGene.of(0, 0, 2), SynapseGene.of(1, 1, 2)));
    var axis = new Axis(FIRST, -3, 3, 40);
    Basins b =
        Basins.calculate(
            Setup.of(genome), axis, new Axis(SECOND, -3, 3, 20), 200, 9, 1e-4, Monitor.NONE);
    assertEquals(4, b.attractors().size());
    int[] corners = {b.attractor()[0][0], b.attractor()[0][39], b.attractor()[19][0], b.attractor()[19][39]};
    assertEquals(4, Arrays.stream(corners).distinct().count());
    for (int row = 0; row < 20; row++) {
      for (int column = 0; column < 40; column++) {
        assertEquals(corners[(row < 10 ? 0 : 2) + (column < 20 ? 0 : 1)], b.attractor()[row][column]);
      }
    }
    for (Basins.Attractor a : b.attractors()) {
      assertEquals(200, a.starts());
      assertEquals(1, a.period());
    }
  }

  /** Steady states and cycles side by side; a start on the cycle has settled at once, in whatever phase. */
  @Test
  void cyclesAreFoundInEveryPhase() {
    Setup setup = Setup.of(Examples.single(Transfer.TANH, -2, 0));
    double high = Examples.root(a -> 2 * Math.tanh(a) - a, 0.1, 5);
    Basins b = Basins.calculate(setup, new Axis(FIRST, -high, high, 11), null, 200, 9, 1e-6, Monitor.NONE);
    assertEquals(2, b.attractors().size());
    assertEquals(2, b.attractors().get(0).period());
    assertEquals(10, b.attractors().get(0).starts());
    // Start 0 is the unstable steady state.
    assertEquals(1, b.attractors().get(1).period());
    assertEquals(0, b.steps()[0][5]);
    assertEquals(0, b.steps()[0][0]);
    assertEquals(0, b.steps()[0][10]);
    assertTrue(b.steps()[0][4] > 5);
  }

  @Test
  void chaosIsOneAttractor() {
    Basins b =
        Basins.calculate(
            Setup.of(Examples.chaos(-2.6)),
            new Axis(FIRST, -16, 16, 60),
            new Axis(SECOND, -16, 16, 60),
            400,
            12,
            1e-4,
            Monitor.NONE);
    assertEquals(1, b.attractors().size(), () -> "found " + b.attractors());
    assertEquals(0, b.attractors().getFirst().period());
    assertEquals(Basins.NONE, b.steps()[3][3]);
  }

  @Test
  void growthWithoutLimitIsNoAttractor() {
    NeuronGene n = NeuronGene.of(NeuronType.OUTPUT).withKappa(1.5);
    Genome genome = Genome.of(Transfer.TANH, List.of(n), List.of());
    for (int warmUp : new int[] {100, 3000}) {
      Basins b = Basins.calculate(Setup.of(genome), new Axis(FIRST, 1, 2, 3), null, warmUp, 9, 1e-4, Monitor.NONE);
      assertTrue(b.attractors().isEmpty());
      assertEquals(Basins.NONE, b.attractor()[0][0]);
      PeriodMap map =
          PeriodMap.calculate(
              Setup.of(genome).withStart(0, 1),
              new Axis(new Parameter.Bias(0), 0, 1, 2),
              new Axis(FIRST, 1, 2, 2),
              PeriodMap.ALL_NEURONS,
              warmUp,
              9,
              1e-4,
              Monitor.NONE);
      assertEquals(0, map.period()[1][1]);
    }
  }

  /** With kappa 1 and nothing else, every point stays where it is. */
  @Test
  void aLineOfSteadyStatesDoesNotFillTheMemory() {
    NeuronGene n = NeuronGene.of(NeuronType.OUTPUT).withKappa(1);
    Genome genome = Genome.of(Transfer.TANH, List.of(n), List.of());
    Basins b = Basins.calculate(Setup.of(genome), new Axis(FIRST, -9, 9, 1000), null, 10, 9, 1e-4, Monitor.NONE);
    assertEquals(Basins.MAX_ATTRACTORS, b.attractors().size());
    assertEquals(Basins.NONE, b.attractor()[0][999]);
  }

  @Test
  void onlyStartingPointsMakeBasins() {
    Setup setup = Setup.of(Examples.random(1));
    for (Parameter p : List.of(FIRST, new Parameter.Bias(2), new Parameter.Activation(99))) {
      assertThrows(
          IllegalArgumentException.class,
          () -> Basins.calculate(setup, new Axis(p, 0, 1, 2), null, 1, 1, 1e-4, Monitor.NONE));
    }
  }
}
