package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import Evolution.EvoObject;
import Evolution.Population;
import Evolution.Random.Poisson;
import isee.wallingford.EvolutionSettings;
import isee.wallingford.Selection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The new selection gives everyone exactly as many offspring as the old one, with the same random numbers. */
class NewSelectionTest {
  @Test
  void selectsLikeTheOldProgram() {
    int children = 0;
    for (int n = 0; n < 500; n++) {
      var random = new Random(n);
      int size = 2 + random.nextInt(120);
      double[] fitness = random.doubles(size).map(x -> 100 * x - 30).sorted().toArray();
      for (int i = 0; i < size / 2; i++) {
        double other = fitness[i];
        fitness[i] = fitness[size - 1 - i];
        fitness[size - 1 - i] = other;
      }
      int populationSize = 5 + random.nextInt(80); // The old program allows no less than 5.
      double strength = 3 * random.nextDouble();
      int keepBest = random.nextInt(4);

      List<Integer> old = old(fitness, populationSize, strength, keepBest, n);
      int[] now =
          Selection.offspring(
              fitness,
              EvolutionSettings.of(
                  Map.of(
                      "populationSize", "" + populationSize,
                      "selectionStrength", "" + strength,
                      "keepBest", "" + keepBest,
                      "legacy", "" + (n % 2 == 0))),
              new Random(n));
      var survivors = new ArrayList<Integer>();
      for (int o : now) {
        if (o > 0) {
          survivors.add(o);
          children += o;
        }
      }
      assertEquals(old, survivors, "population " + n);
    }
    assertTrue(children > 10_000);
  }

  private static List<Integer> old(double[] fitness, int populationSize, double strength, int keepBest, long seed) {
    Population population = Old.population("p", populationSize, 0);
    Old.set(population, "poissonRand", new Poisson(new Random(seed)));
    population.setBirthGamma(strength);
    population.setSaveNBest(keepBest);
    population.setCostNeu(0);
    population.setCostSyn(0);
    EvoObject first = population.getParents().object(0);
    population.getParents().clear();
    for (double f : fitness) {
      EvoObject individual = new EvoObject(first, new Random(0), Old.gauss(0));
      individual.setOutPerf(f, 0, 0);
      population.getParents().add(individual);
    }
    population.selection();
    var counts = new ArrayList<Integer>();
    for (int i = 0; i < population.getParents().size(); i++) {
      counts.add(population.getParents().object(i).getCount());
    }
    return counts;
  }
}
