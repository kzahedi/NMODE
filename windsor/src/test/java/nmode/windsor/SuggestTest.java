package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.brightwell.Basins;
import nmode.brightwell.Liapunov;
import nmode.brightwell.Monitor;
import nmode.brightwell.PeriodMap;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.Transfer;
import nmode.windsor.Plan.Span;
import nmode.windsor.Variable.Kind;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;

class SuggestTest {
  private static final Genome TWELVE = Nets.random(4, 1, 7, 43, 2.5, 2);

  @Test
  void firstPicturesOfTheChaoticNetworkShowChaosAndOrder() {
    var l = (Liapunov) Suggest.first(Nets.chaos(), Tool.LIAPUNOV, Monitor.NONE).calculate(8, Monitor.NONE);
    long chaotic = Arrays.stream(l.exponents()).filter(e -> e[0] > 0.01).count();
    assertTrue(chaotic > l.exponents().length / 5 && chaotic < l.exponents().length * 4 / 5, "chaotic " + chaotic);

    var p = (PeriodMap) Suggest.first(Nets.chaos(), Tool.PERIODS, Monitor.NONE).calculate(8, Monitor.NONE);
    assertTrue(Arrays.stream(p.period()).flatMapToInt(Arrays::stream).distinct().count() >= 5);
  }

  @Test
  void firstBasinsShowAllBehaviours() {
    // The start at exactly 0 may be there as a third one, because it never leaves.
    Basins memory = basins(Nets.memory());
    double all = memory.x().count() * (double) memory.y().count();
    assertTrue(memory.attractors().get(1).starts() > 0.4 * all);
    assertTrue(basins(TWELVE).attractors().size() >= 2);
  }

  private static Basins basins(Genome genome) {
    return (Basins) Suggest.first(genome, Tool.BASINS, Monitor.NONE).calculate(8, Monitor.NONE);
  }

  @Test
  void alwaysTheSameForTheSameNetwork() {
    for (Tool tool : Tool.values()) {
      assertEquals(Suggest.first(TWELVE, tool, Monitor.NONE), Suggest.first(TWELVE, tool, Monitor.NONE), tool.label);
    }
  }

  @Test
  void rangesAreRoundAndHoldThePresentValue() {
    for (Variable v : Variable.all(TWELVE, List.of(Kind.values()))) {
      Span range = Suggest.range(TWELVE, v);
      double value = v.value(TWELVE);
      assertTrue(range.from() < value && value < range.to(), v + " " + range);
      assertTrue(Double.toString(range.from()).length() <= 6 && !range.toString().contains("-0.0,"), range.toString());
    }
    assertEquals(new Span(-40, 0), Suggest.range(Nets.chaos(), new Variable(Kind.WEIGHT, 0)));
  }

  @Test
  void largeNetworksGetFewerPoints() {
    Genome large = Nets.random(5, 5, 95, 2000, 1, 1);
    for (Tool tool : Tool.values()) {
      double cost = Suggest.cost(Suggest.first(large, tool, Monitor.NONE));
      assertTrue(cost < 3e10, tool + " " + cost);
    }
  }

  @Test
  void canBeCancelledAndSaysWhyThereIsNothing() {
    Monitor cancelled =
        new Monitor() {
          @Override
          public boolean cancelled() {
            return true;
          }
        };
    assertThrows(CancellationException.class, () -> Suggest.first(TWELVE, Tool.PERIODS, cancelled));
    Genome inputs = Genome.of(Transfer.TANH, List.of(NeuronGene.of(NeuronType.INPUT)), List.of());
    var problem =
        assertThrows(IllegalArgumentException.class, () -> Suggest.first(inputs, Tool.BASINS, Monitor.NONE));
    assertEquals("This network has only inputs, so nothing happens in it", problem.getMessage());
  }
}
