package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import isee.cholsey.Genome;
import isee.cholsey.SynapseGene;
import isee.wallingford.EvolutionSettings;
import isee.wallingford.Mutation;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * One mutation step of the new code on the parents of {@link MutationStep}, compared with what the old code recorded.
 * With the {@code legacy} setting they must not differ, for several seeds.
 */
class NewMutationTest {
  @TempDir Path temp;

  @Test
  void mutatesLikeTheOldProgram() throws Exception {
    for (int seed = 1; seed <= 4; seed++) {
      assertEquals(List.of(), differences(seed, Map.of("legacy", "true")), "seed " + seed);
    }
  }

  @Test
  void smallMistakesAreFound() throws Exception {
    assertTrue(differences(1, Map.of("legacy", "true", "weightStep", "0.25")).contains("weightChange"));
    assertTrue(differences(1, Map.of("legacy", "true", "newNeuron", "0.25")).contains("neurons"));
    assertTrue(differences(1, Map.of("legacy", "true", "newSynapse", "0.2")).contains("synapses"));
    // Smaller mistakes, such as 0.25 instead of 0.3, are not always found.
    assertTrue(differences(1, Map.of("legacy", "true", "connectivity", "0.25")).contains("neurons"));
  }

  /** The corrected mistakes concern so few offspring (2.4%) that one step looks like that of the old program. */
  @Test
  void correctionsHardlyChangeOneStep() throws Exception {
    assertEquals(List.of(), differences(1, Map.of()));
  }

  private List<String> differences(int seed, Map<String, String> settings) throws Exception {
    var parentRandom = new Random(77);
    var parents = new Genome[MutationStep.PARENTS];
    for (int i = 0; i < parents.length; i++) {
      parents[i] = NewNetworkTest.genome(MutationStep.parent(parentRandom, i % 4));
    }
    var mutation = new Mutation(EvolutionSettings.of(new HashMap<>(settings)));
    var random = new Random(seed);
    Path file = temp.resolve("sample.csv");
    try (PrintWriter out = Csv.write(file, "parent," + String.join(",", MutationStep.COLUMNS))) {
      for (int i = 0; i < MutationStep.OFFSPRING; i++) {
        write(out, i % parents.length, mutation.mutate(parents[i % parents.length], random));
      }
    }
    return MutationStep.differences(
        Csv.read(file), Csv.read(TestData.folder("baseline").resolve("mutation-step.csv")));
  }

  /** The same numbers as {@code MutationStep.writeRow}. */
  private static void write(PrintWriter out, int parent, Genome genome) {
    double[] sizes = genome.synapses().stream().mapToDouble(SynapseGene::strength).map(Math::abs).toArray();
    double unchanged = 0;
    double sum = 0;
    int changed = 0;
    for (double size : sizes) {
      double change = Math.abs(size - MutationStep.WEIGHT);
      if (change == 0) {
        unchanged++;
      } else if (change < 1) {
        sum += change;
        changed++;
      }
    }
    Csv.row(
        out,
        parent,
        genome.neurons().size(),
        sizes.length,
        unchanged / Math.max(1, sizes.length),
        sum / Math.max(1, changed),
        genome.neurons().stream().mapToDouble(n -> Math.abs(n.bias())).sum());
  }
}
