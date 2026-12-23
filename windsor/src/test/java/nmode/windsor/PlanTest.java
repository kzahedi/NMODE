package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.brightwell.Axis;
import nmode.brightwell.Bifurcation;
import nmode.brightwell.Monitor;
import nmode.brightwell.Parameter;
import nmode.brightwell.Reading;
import nmode.brightwell.Setup;
import nmode.brightwell.Sweep;
import nmode.brightwell.Transient;
import nmode.windsor.Plan.Span;
import nmode.windsor.Variable.Kind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanTest {
  private static final Variable BIAS = new Variable(Kind.BIAS, 1);

  @Test
  void tableIsThatOfTheEngine(@TempDir Path folder) throws IOException {
    Plan plan =
        Plan.of(Nets.chaos(), Tool.BIFURCATION).withX(BIAS, new Span(1, 5)).with("points", 30).with("steps", 20)
            .with(Sweep.DOWNWARDS);
    Path file = folder.resolve("b.csv");
    new Outcome(plan, plan.calculate(1, Monitor.NONE), false).writeCsv(file);
    var expected = new StringBuilder();
    Bifurcation.calculate(
            Setup.of(Nets.chaos()).withRandomStart(1), new Axis(new Parameter.Bias(1), 1, 5, 30), Sweep.DOWNWARDS,
            List.of(Reading.output(0)), 1000, 20, Monitor.NONE)
        .writeCsv(expected);
    assertEquals(expected.toString(), Files.readString(file));
  }

  @Test
  void everyToolCalculatesAndWritesATable(@TempDir Path folder) throws IOException {
    for (Tool tool : Tool.values()) {
      for (var genome : List.of(Nets.chaos(), Nets.memory(), Nets.controller())) {
        Plan plan = Suggest.first(genome, tool, Monitor.NONE);
        plan = plan.values().asMap().containsKey("points") ? plan.with("points", 20) : plan;
        Path file = folder.resolve(tool + ".csv");
        new Outcome(plan, plan.calculate(1, Monitor.NONE), false).writeCsv(file);
        assertTrue(Files.readAllLines(file).size() > 1, tool.label);
      }
    }
  }

  @Test
  void pulseLastsFromAQuarterToHalfOfTheTime() {
    Plan plan =
        Plan.of(Nets.controller(), Tool.TRANSIENTS).withX(new Variable(Kind.INPUT, 1)).with("steps", 40)
            .withInputs(List.of(0.0, -0.1, 0.0, 0.0));
    double[] force = ((Transient) plan.calculate(1, Monitor.NONE)).values()[0];
    double before = Math.tanh(-0.9);
    double during = Math.tanh(9);
    assertEquals(41, force.length);
    for (int t = 3; t < 40; t++) {
      // The answer comes one step after the input.
      assertEquals(t > 11 && t < 20 ? during : t > 21 || t < 10 ? before : force[t], force[t], 1e-9, "step " + t);
    }
  }

  @Test
  void anotherToolKeepsWhatBothHave() {
    Plan plan =
        Plan.of(Nets.chaos(), Tool.BIFURCATION).withX(BIAS, new Span(1, 5)).with("points", 77).with("start", 4)
            .with(Sweep.UPWARDS);
    Plan other = plan.as(Tool.LIAPUNOV);
    assertEquals(BIAS, other.x());
    assertEquals(new Span(1, 5), other.rangeX());
    assertEquals(4, other.values().whole("start"));
    assertEquals(Sweep.UPWARDS, other.sweep());
    assertEquals(1000, other.values().whole("steps"));
  }

  @Test
  void basinsAndStepsToSettleShareTheirNumbers() {
    Plan basins = Suggest.first(Nets.memory(), Tool.BASINS, Monitor.NONE);
    assertTrue(basins.sameNumbers(basins.as(Tool.SETTLING)));
    assertFalse(basins.sameNumbers(basins.with("start", 2)));
    assertTrue(basins.sameNumbers(basins.withView(new Span(0, 1), null)));
  }
}
