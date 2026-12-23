package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.brightwell.Monitor;
import nmode.cholsey.Genome;
import nmode.windsor.Findings.Look;
import nmode.windsor.Plan.Span;
import nmode.windsor.Variable.Kind;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class FindingsTest {
  private static final Variable BIAS = new Variable(Kind.BIAS, 1);

  private static Findings of(Plan plan) {
    return new Findings(
        new Outcome(plan, plan.calculate(1, Monitor.NONE), false), NeuronNames.of(plan.genome(), null));
  }

  private static Plan first(Genome genome, Tool tool) {
    return Suggest.first(genome, tool, Monitor.NONE);
  }

  @Test
  void chaosAndCyclesInWords() {
    Findings f = of(Plan.of(Nets.chaos(), Tool.LIAPUNOV).withX(BIAS, new Span(3, 3.5)).with("points", 5));
    assertTrue(f.summary().startsWith("Chaos for "), f.summary());
    assertEquals("Chaos", f.at(3, 0).lines().getLast());

    Findings cycle = of(Plan.of(Nets.chaos(), Tool.BIFURCATION).withX(BIAS, new Span(0.5, 1)).with("points", 3));
    assertEquals("A cycle for 100% of the values.", cycle.summary());
    assertEquals(List.of("Bias of Output 2: 0.750", "Cycle of 2 steps"), cycle.at(0.74, 0).lines().subList(0, 2));
  }

  @Test
  void aPointCanBeTakenOverIntoTheNetwork() {
    Plan plan =
        Plan.of(Nets.chaos(), Tool.PERIODS).withX(BIAS, new Span(0, 6))
            .withY(new Variable(Kind.WEIGHT, 0), new Span(-40, 0)).with("points", 5);
    Genome changed = of(plan).at(1.6, -31).in(Nets.chaos());
    assertEquals(1.5, changed.neurons().get(1).bias());
    assertEquals(-30, changed.synapses().getFirst().strength());
    assertNull(of(first(Nets.memory(), Tool.BASINS).with("points", 5)).at(0, 0).in(Nets.memory()));
  }

  @Test
  void basinsInWords() {
    Findings two = of(first(Nets.memory(), Tool.BASINS).with("points", 20));
    assertEquals("2 different behaviours. The network remembers where it started.", two.summary());
    assertEquals(2, two.attractors().size());
    assertTrue(two.attractors().getFirst().startsWith("Steady, Output "), two.attractors().toString());
    Findings one = of(first(Nets.controller(), Tool.BASINS).with("points", 20));
    assertEquals(
        "All starting points lead to the same behaviour. This network has no loops, so it always comes to rest.",
        one.summary());
  }

  @Test
  void restIsSeenInTransients() {
    assertEquals("At the end it is at rest.", of(first(Nets.controller(), Tool.TRANSIENTS)).summary());
    assertTrue(of(first(Nets.chaos(), Tool.TRANSIENTS)).summary().startsWith("At the end it does not repeat"));
  }

  @Test
  void everyPeriodHasALookAndOnlySomeShareOne() {
    assertEquals(Look.NONE, Findings.look(0));
    assertEquals(Look.STEADY, Findings.look(1));
    assertEquals(Look.OTHER, Findings.look(7));
    assertEquals(3, Arrays.stream(new int[] {2, 3, 4}).mapToObj(Findings::look).distinct().count());
    var legend = of(first(Nets.chaos(), Tool.PERIODS).with("points", 40)).periods();
    assertEquals("Period 2", legend.get(Look.TWO));
    assertEquals("None: chaos or longer", legend.get(Look.NONE));
  }

  @Test
  void loopsAreFound() {
    assertTrue(Findings.hasLoops(Nets.chaos()));
    assertFalse(Findings.hasLoops(Nets.controller()));
  }

  @Test
  void smallSharesAreNotRoundedAway() {
    assertEquals("less than 1%", Findings.percent(1, 1000));
    assertEquals("more than 99%", Findings.percent(999, 1000));
    assertEquals("100%", Findings.percent(5, 5));
  }
}
