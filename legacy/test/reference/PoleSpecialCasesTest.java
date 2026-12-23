package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static reference.TestData.TOLERANCE;
import static reference.TestData.assertClose;

import Evolution.Pole.Pole;
import cholsey.Net;
import cholsey.Transferfunction;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PoleSpecialCasesTest {

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  @Test
  void everyStepIsReproduced() throws Exception {
    List<Csv.Row> rows = Csv.read(TestData.folder("pole").resolve("special-steps.csv"));
    assertEquals(675, rows.size());
    var pole = Old.pole(1);
    for (Csv.Row row : rows) {
      PolePhysics.setState(
          pole, row.number("x"), row.number("angle"), row.number("xSpeed"), row.number("angleSpeed"),
          row.number("force"));
      boolean failed = pole.updatePoleSystem();
      assertEquals(Boolean.parseBoolean(row.text("failed")), failed, row.toString());
      assertClose(row.number("xAfter"), pole.getLocCar(), TOLERANCE, "x");
      assertClose(row.number("angleAfter"), pole.getAngPole(), TOLERANCE, "angle");
      assertClose(row.number("xSpeedAfter"), pole.getRateLocCar(), TOLERANCE, "xSpeed");
      assertClose(row.number("angleSpeedAfter"), pole.getRateAngPole(), TOLERANCE, "angleSpeed");
    }
  }

  @Test
  void everyEvaluationIsReproduced() throws Exception {
    List<Csv.Row> rows = Csv.read(TestData.folder("pole").resolve("special-evaluations.csv"));
    assertEquals(PoleSpecialCases.EVALUATIONS, rows.size());
    for (Csv.Row row : rows) {
      double[] weights = new double[row.integer("inputs")];
      String[] names = {"wX", "wAngle", "wXSpeed", "wAngleSpeed"};
      for (int i = 0; i < weights.length; i++) {
        weights[i] = row.number(names[i]);
      }
      var transfer =
          row.text("transfer").equals(Transferfunction.TANH.toXML()) ? Transferfunction.TANH : Transferfunction.SIGM;
      Net net =
          PoleSpecialCases.controller(
              transfer, weights, row.number("wSelf"), row.number("bias"), row.number("kappa"));
      Pole pole =
          PoleSpecialCases.evaluate(
              net, row.integer("maxSteps"), row.integer("scoredSteps"), row.number("startX"),
              row.number("startAngle"), row.number("startActivation"));
      assertEquals(row.integer("steps"), (int) pole.getSimTime(), row.toString());
      assertClose(row.number("fitness"), pole.getOutputPerf(), 1e-9, "fitness");
    }
  }
}
