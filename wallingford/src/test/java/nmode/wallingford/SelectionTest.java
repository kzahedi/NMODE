package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Map;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SelectionTest {
  /** Bug 1: here the original gives NaN and the population dies out. */
  @Test
  void equalFitnessGivesEqualChances() {
    double[] rates = Selection.birthRates(new double[] {5, 5, 5, 5}, 0.55, 50);
    assertArrayEquals(new double[] {12.5, 12.5, 12.5, 12.5}, rates, 1e-12);
    assertTrue(Double.isNaN(Selection.legacyBirthRates(new double[] {5, 5, 5, 5}, 0.55, 50)[0]));
  }

  @Test
  void oneIndividualIsEnough() {
    assertArrayEquals(new double[] {50}, Selection.birthRates(new double[] {3}, 0.55, 50), 1e-12);
  }

  @Test
  void invalidFitnessGetsNoOffspringAndHarmsNobody() {
    double[] with = Selection.birthRates(new double[] {3, 2, 1, Double.NaN, Double.NEGATIVE_INFINITY}, 0.55, 50);
    double[] without = Selection.birthRates(new double[] {3, 2, 1}, 0.55, 50);
    assertArrayEquals(without, Arrays.copyOf(with, 3));
    assertEquals(0, with[3]);
    assertEquals(0, with[4]);
  }

  @Test
  void allInvalidStillGivesOffspring() {
    assertArrayEquals(
        new double[] {25, 25}, Selection.birthRates(new double[] {Double.NaN, Double.NaN}, 0.55, 50), 1e-12);
  }

  @Test
  void ratesAddUpToThePopulationAndGrowWithFitness() {
    double[] rates = Selection.birthRates(new double[] {10, 7, 4, 1}, 2, 80);
    assertEquals(80, Arrays.stream(rates).sum(), 1e-9);
    for (int i = 1; i < rates.length; i++) {
      assertTrue(rates[i] < rates[i - 1]);
    }
  }

  @Test
  void bestStay() {
    var settings = EvolutionSettings.of(Map.of("populationSize", "1", "keepBest", "3"));
    double[] fitness = new double[200];
    for (int i = 0; i < fitness.length; i++) {
      fitness[i] = -i;
    }
    for (int seed = 0; seed < 50; seed++) {
      int[] offspring = Selection.offspring(fitness, settings, new SplittableRandom(seed));
      assertTrue(offspring[0] > 0 && offspring[1] > 0 && offspring[2] > 0);
    }
  }

  /** A mean above 745 makes exp(-mean) 0, which would stop counting too late or too early. */
  @ParameterizedTest
  @ValueSource(doubles = {0.3, 4, 60, 499, 501, 3000})
  void poissonHasMeanAndVarianceOfItsRate(double mean) {
    var random = new SplittableRandom(1);
    int n = 20_000;
    double sum = 0;
    double squares = 0;
    for (int i = 0; i < n; i++) {
      double x = Selection.poisson(mean, random);
      sum += x;
      squares += x * x;
    }
    double average = sum / n;
    double variance = squares / n - average * average;
    assertEquals(mean, average, 5 * Math.sqrt(mean / n));
    assertEquals(mean, variance, 5 * mean * Math.sqrt((2 + 1 / mean) / n));
  }
}
