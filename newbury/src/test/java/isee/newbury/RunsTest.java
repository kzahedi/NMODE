package isee.newbury;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import isee.donnington.Tasks;
import isee.wallingford.Evolution;
import isee.wallingford.RunConfig;
import isee.wallingford.RunFolder;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunsTest {
  @TempDir Path temp;

  private void isee(String... args) {
    var text = new ByteArrayOutputStream();
    var out = new PrintStream(text, true, StandardCharsets.UTF_8);
    assertEquals(0, Main.run(out, out, args), () -> text.toString(StandardCharsets.UTF_8));
  }

  /** Settings that were changed during a run belong to its configuration. */
  @Test
  void configurationWithChangesGivesTheSameRunAgain() throws Exception {
    Path first = temp.resolve("first");
    isee(
        "run", first.toString(), "--task", "pole", "--set", "steps=20", "--set", "populationSize=10",
        "--generations", "3", "--threads", "1");
    RunFolder folder = RunFolder.open(first, Tasks::named);
    RunConfig before = folder.config();
    try (Evolution evolution = folder.resume(1)) {
      evolution.change(before.evolution().with("populationSize", "25"));
      for (int i = 0; i < 3; i++) {
        folder.append(evolution.next(), evolution);
      }
    }
    Path second = temp.resolve("second");
    isee(
        "run", second.toString(), "--config", first.resolve("config.json").toString(), "--generations", "6",
        "--threads", "1");
    for (String file : new String[] {"config.json", "individuals.csv", "networks.jsonl", "checkpoint.json"}) {
      assertArrayEquals(Files.readAllBytes(first.resolve(file)), Files.readAllBytes(second.resolve(file)), file);
    }
  }
}
