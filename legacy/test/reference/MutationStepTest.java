package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import Evolution.Population;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MutationStepTest {
  private static List<Csv.Row> reference;
  @TempDir Path temp;

  @BeforeAll
  static void read() throws Exception {
    Old.silence();
    reference = Csv.read(TestData.folder("baseline").resolve("mutation-step.csv"));
  }

  @Test
  void otherSeedMatches() throws Exception {
    assertEquals(MutationStep.OFFSPRING, reference.size());
    assertEquals(List.of(), differences(p -> {}));
  }

  @Test
  void smallMistakesAreFound() throws Exception {
    assertTrue(differences(p -> p.setChangeWeightIntens(0.25)).contains("weightChange"));
    assertTrue(differences(p -> p.setChangeWeightProb(0.8)).contains("unchangedWeights"));
    assertTrue(differences(p -> p.setDelSynProb(0.5)).contains("synapses"));
    assertTrue(differences(p -> p.setDelNeuProb(0.3)).contains("neurons"));
    assertTrue(differences(p -> p.setChangeBiasProb(0)).contains("bias"));
  }

  private List<String> differences(Consumer<Population> settings) throws Exception {
    Path file = temp.resolve("sample.csv");
    MutationStep.write(file, 2000, settings);
    return MutationStep.differences(Csv.read(file), reference);
  }
}
