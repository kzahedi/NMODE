package reference;

import Evolution.EvoObject;
import Evolution.Evolution;
import Evolution.Pole.Pole;
import Evolution.Population;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** An evolution file as the old program writes it, and what is in it. */
public final class EvolutionFile {
  static final int POPULATIONS = 2;
  static final int GENERATIONS = 10;
  static final int BEST = 5;

  private EvolutionFile() {}

  static void record(Path folder) throws IOException {
    Files.createDirectories(folder);
    var evolution = new Evolution(1, 20);
    var populations = new ArrayList<Population>();
    evolution.getPopulations().clear();
    for (int p = 0; p < POPULATIONS; p++) {
      var population = Old.population("pop" + (p + 1), 20, 100 + p);
      // Lower costs than the default, so that networks with hidden neurons survive.
      population.setCostNeu(0.1);
      population.setCostSyn(0.05);
      population.setChangeDecayProb(0.3);
      population.setDecayLim(0.9);
      population.setChangeDecayIntens(0.2);
      populations.add(population);
      evolution.getPopulations().add(population);
    }
    evolution.setBestNetsFile(folder.resolve("evolution.xml").toFile());
    evolution.setCountBest(BEST);
    evolution.openLoggingFile();

    var random = new Random(5);
    Pole pole = Old.pole(6);
    try (PrintWriter out =
        Csv.write(
            folder.resolve("evolution.csv"),
            "generation,population,index,outputPerformance,systemPerformance,age,neurons,synapses")) {
      for (int generation = 0; generation < GENERATIONS; generation++) {
        Old.set(evolution, "generation", generation);
        for (int p = 0; p < POPULATIONS; p++) {
          Population population = populations.get(p);
          population.reproduction();
          population.variation();
          Old.evaluate(population, pole, random);
          population.selection();
          int index = 0;
          for (EvoObject e : written(population)) {
            Csv.row(
                out, generation, p, index++, e.getOutPerf(), e.getPerformance(), e.getAge(), e.getNet().size(),
                Networks.synapses(e.getNet()).size());
          }
        }
        evolution.writeCurrentEvoStep();
      }
    }
    evolution.closeLoggingFile();
  }

  /** The old program writes the best individuals and then the oldest one. */
  private static List<EvoObject> written(Population population) {
    var parents = population.getParents();
    var result = new ArrayList<EvoObject>();
    for (int i = 0; i < Math.min(BEST, parents.size()); i++) {
      result.add(parents.object(i));
    }
    result.add(population.getOldestEvoObject());
    return result;
  }
}
