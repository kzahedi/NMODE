package isee.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AxisTest {
  @Test
  void roundNumbers() {
    assertEquals(List.of(0.0, 25.0, 50.0, 75.0, 100.0), Axis.of(0, 98.1, 4, false).lines());
    assertEquals(List.of(-10.0, 0.0, 10.0, 20.0), Axis.of(-3, 17, 3, false).lines());
    assertEquals(1, Axis.of(0, 1.4, 4, false).digits());
    assertEquals(1, Axis.of(0, 3, 8, true).step());
  }

  @ParameterizedTest
  @CsvSource({"0,0", "0,1e-6", "-5,-1", "3,3", "0,1e12", "NaN,NaN", "-Infinity,Infinity", "-1e6,20"})
  void everyRangeGivesAFewLines(double low, double high) {
    Axis axis = Axis.of(low, high, 4, false);
    assertTrue(axis.max() > axis.min() && axis.min() <= 0 && axis.max() >= 0);
    int lines = axis.lines().size();
    assertTrue(lines >= 2 && lines <= 7, axis + " has " + lines);
  }
}
