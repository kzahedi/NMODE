package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import isee.donnington.Task;
import isee.donnington.Tasks;
import isee.donnington.Values;
import isee.wallingford.Evolution;
import isee.wallingford.EvolutionSettings;
import isee.wallingford.Generation;
import isee.wallingford.Individual;
import isee.wallingford.NetworkPlan;
import isee.wallingford.RunConfig;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The runs of {@link Baseline} with the new evolution: 30 runs with 200 generations on the old pole. */
class NewEvolutionTest {
  @TempDir Path temp;

  @Test
  void learnsLikeTheOldProgram() throws Exception {
    assertEquals(List.of(), differences("legacy", 1, Map.of("legacy", "true")));
  }

  @Test
  void otherSettingsAreFound() throws Exception {
    assertTrue(!differences("step", 1, Map.of("legacy", "true", "weightStep", "0.4")).isEmpty());
    assertTrue(!differences("cost", 1, Map.of("legacy", "true", "synapseCost", "1")).isEmpty());
    assertTrue(!differences("selection", 1, Map.of("legacy", "true", "selectionStrength", "1")).isEmpty());
  }

  /** The corrected mistakes do not change how well this task is learned. */
  @Test
  void correctionsDoNoHarm() throws Exception {
    assertEquals(List.of(), differences("corrected", 1, Map.of()));
  }

  private List<String> differences(String name, long firstSeed, Map<String, String> settings) throws Exception {
    var all = new HashMap<>(settings);
    all.put("sameStarts", "false");
    Path file = temp.resolve(name + ".csv");
    write(file, firstSeed, all);
    List<Comparison.Result> results =
        Comparison.compare(Csv.read(file), Csv.read(TestData.folder("baseline").resolve("generations.csv")));
    return results.stream().filter(Comparison.Result::differs).map(Comparison.Result::name).toList();
  }

  private static void write(Path file, long firstSeed, Map<String, String> settings) throws Exception {
    Task task = new UnusedOutput(Tasks.named("old-pole"));
    try (PrintWriter out =
        Csv.write(file, "run,generation,individuals,bestFitness,meanFitness,bestNeurons,bestSynapses")) {
      for (int run = 0; run < Baseline.RUNS; run++) {
        var config =
            new RunConfig(
                firstSeed + run, task, new Values(task.parameters(), Map.of()), NetworkPlan.STANDARD,
                EvolutionSettings.of(settings));
        try (var evolution = new Evolution(config, 4)) {
          for (int g = 1; g <= Baseline.GENERATIONS; g++) {
            Generation generation = evolution.next();
            Individual best = generation.fittest();
            Csv.row(
                out, run, g, generation.individuals().size(), best.fitness(), generation.mean(Individual::fitness),
                best.genome().neurons().size(), best.genome().synapses().size());
          }
        }
      }
    }
  }
}
