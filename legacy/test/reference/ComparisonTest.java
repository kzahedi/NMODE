package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComparisonTest {

  @Test
  void acceptsTheBaselineItself() throws Exception {
    List<Csv.Row> rows = baseline();
    assertTrue(Comparison.compare(rows, rows).stream().noneMatch(Comparison.Result::differs));
  }

  @Test
  void noticesOneSynapseMore() throws Exception {
    List<Csv.Row> rows = baseline();
    List<Csv.Row> changed = rows.stream().map(row -> {
      var values = new LinkedHashMap<>(row.values());
      values.put("bestSynapses", Integer.toString(row.integer("bestSynapses") + 1));
      return new Csv.Row(values);
    }).toList();
    for (Comparison.Result result : Comparison.compare(changed, rows)) {
      assertEquals(result.name().startsWith("synapses"), result.differs(), result.name());
    }
  }

  @Test
  void pValuesMatchTheOnesOfScipy() {
    // scipy.stats.mannwhitneyu(a, b, method="asymptotic")
    double[] a = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
    double[] b = {4.5, 5.5, 6.5, 7.5, 8.5, 9.5, 10.5, 11.5, 12.5, 13.5};
    assertEquals(0.031209012771740218, Comparison.mannWhitney(a, b), 1e-6);
    assertEquals(1, Comparison.mannWhitney(a, a), 1e-6);
    double[] tiedA = {1, 1, 2, 2, 2, 3, 3, 4, 5, 5, 5, 6};
    double[] tiedB = {2, 3, 3, 4, 4, 5, 5, 6, 6, 6, 7, 7};
    assertEquals(0.03798559762795829, Comparison.mannWhitney(tiedA, tiedB), 1e-6);
  }

  private static List<Csv.Row> baseline() throws Exception {
    return Csv.read(TestData.folder("baseline").resolve("generations.csv"));
  }
}
