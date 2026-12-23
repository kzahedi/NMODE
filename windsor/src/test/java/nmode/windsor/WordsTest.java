package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import nmode.donnington.Channel;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WordsTest {
  @Test
  void namesBecomeWords() {
    assertEquals("Selection strength", Words.label("selectionStrength"));
    assertEquals("Old pole", Words.label("old-pole"));
    assertEquals("Run 12", Words.run(Path.of("/tmp/run-12")));
    assertEquals("my_runB", Words.run(Path.of("/tmp/my_runB")));
    assertEquals("Rotation 3", NeuronNames.channel(new Channel("angle speed 3", -1, 1)));
    assertEquals("Left light", NeuronNames.channel(new Channel("left light", -1, 1)));
  }

  @Test
  void tasksSayWhatMatters() {
    var pole = Tasks.named("pole");
    assertEquals("Pole, 1 segment", Words.task(pole, new Values(pole.parameters(), Map.of())));
    assertEquals(
        "Pole, 3 segments, without speeds",
        Words.task(pole, new Values(pole.parameters(), Map.of("segments", "3", "speeds", "false"))));
  }

  @Test
  void numbersAreReadable() {
    assertEquals("0.000002", Words.exact(2e-6));
    assertEquals("1000", Words.exact(1000));
    assertEquals("0.2", Words.exact(0.2));
    assertEquals(1.0 / 3, Double.parseDouble(Words.exact(1.0 / 3)));
    assertEquals("0.0", Words.number(-0.01, 1));
    assertEquals("\u22120.3", Words.number(-0.31, 1));
    assertEquals("none", Words.number(Double.NaN, 1));
  }

  @Test
  void problemsAreSentences() {
    assertEquals("There is no file /x", Words.problem(new NoSuchFileException("/x")));
    assertEquals("No space left on device", Words.problem(new IOException("No space left on device")));
    assertEquals("Unexpected problem: NullPointerException", Words.problem(new NullPointerException()));
  }

  @Test
  void oldSpellingOfTheEmptyRuleIsNotShown() {
    assertEquals("Empty", Words.rule(new nmode.cholsey.EmptyRule().name()));
    assertEquals("Hebb", Words.rule("Hebb"));
  }
}
