package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static reference.TestData.TOLERANCE;
import static reference.TestData.assertClose;

import cholsey.Net;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PoleReferenceTest {

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  @Test
  void everyStepIsReproduced() throws Exception {
    List<Csv.Row> rows = Csv.read(TestData.folder("pole").resolve("steps.csv"));
    assertEquals(PolePhysics.STEPS, rows.size());
    var pole = Old.pole(1);
    for (Csv.Row row : rows) {
      PolePhysics.setState(
          pole, row.number("x"), row.number("angle"), row.number("xSpeed"), row.number("angleSpeed"),
          row.number("force"));
      boolean failed = pole.updatePoleSystem();
      assertEquals(Boolean.parseBoolean(row.text("failed")), failed);
      assertClose(row.number("xAfter"), pole.getLocCar(), TOLERANCE, "x");
      assertClose(row.number("angleAfter"), pole.getAngPole(), TOLERANCE, "angle");
      assertClose(row.number("xSpeedAfter"), pole.getRateLocCar(), TOLERANCE, "xSpeed");
      assertClose(row.number("angleSpeedAfter"), pole.getRateAngPole(), TOLERANCE, "angleSpeed");
    }
  }

  @Test
  void everyEvaluationIsReproduced() throws Exception {
    List<Csv.Row> rows = Csv.read(TestData.folder("pole").resolve("evaluations.csv"));
    assertEquals(PolePhysics.EVALUATIONS, rows.size());
    for (Csv.Row row : rows) {
      double[] weights = {
        row.number("wX"), row.number("wAngle"), row.number("wXSpeed"), row.number("wAngleSpeed")
      };
      Net net = PolePhysics.controller(weights, row.number("bias"), row.number("kappa"));
      // The old code draws the start itself, so it is given generators that return the recorded start.
      var pole = Old.pole(0);
      Old.set(
          pole,
          "rand",
          fixed(row.number("startX") / 1.8 / 2 + 0.5, row.number("startAngle") / (Math.PI / 15.0) / 2 + 0.5));
      Old.set(net, "random", fixed((row.number("startActivation") + 1) / 2));
      pole.evaluate(net);
      assertEquals(row.integer("steps"), (int) pole.getSimTime(), row.toString());
      // Rounding errors grow while a pole falls, so this is less exact than a single step.
      assertClose(row.number("fitness"), pole.getOutputPerf(), 1e-9, "fitness");
    }
  }

  private static Random fixed(double... values) {
    return new Random() {
      private int next;

      @Override
      public double nextDouble() {
        return next < values.length ? values[next++] : 0;
      }
    };
  }
}
