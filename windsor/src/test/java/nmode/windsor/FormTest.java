package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.donnington.Parameter;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Values;
import nmode.wallingford.EvolutionSettings;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FormTest {
  private static final List<Parameter> SOME =
      List.of(
          Parameter.number("weightStep", "How far", 0, 100, 0.2),
          Parameter.whole("size", "How many", 1, 1000, 50),
          Parameter.onOff("dale", "Whether", false),
          Parameter.file("start", "Which", ""));

  private final Form form = new Form(SOME);

  @Test
  void standardValuesOfEveryTaskAndOfTheEvolutionAreFine() {
    for (Task task : Tasks.all()) {
      Values standard = new Values(task.parameters(), Map.of());
      var form = new Form(task.parameters());
      assertEquals(0, form.problems().get());
      assertEquals(0, form.changes().get());
      for (Parameter p : task.parameters()) {
        assertEquals(standard.text(p.name()), form.values().text(p.name()));
      }
    }
    var all = EvolutionSettings.byGroup().values().stream().flatMap(List::stream).toList();
    assertEquals(EvolutionSettings.standard(), new Form(all).values());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "abc", "-0.1", "100.5", "NaN", "Infinity", "1e999", "0,5", "--1"})
  void wrongNumbersAreMarkedAtTheirPlace(String text) {
    form.field("weightStep").text.set(text);
    assertEquals(1, form.problems().get());
    assertTrue(form.field("weightStep").problem.get().startsWith("Must be "), form.field("weightStep").problem.get());
    assertEquals("", form.field("size").problem.get());
    var e = assertThrows(IllegalArgumentException.class, form::values);
    assertTrue(e.getMessage().startsWith("Weight step: Must be"), e.getMessage());
    form.field("weightStep").text.set("0.3");
    assertEquals(0, form.problems().get());
    assertEquals(0.3, form.values().number("weightStep"));
  }

  @Test
  void messageGivesTheLimits() {
    form.field("size").text.set("5000");
    assertEquals("Must be from 1 to 1000", form.field("size").problem.get());
    form.field("size").text.set("2.5");
    assertEquals("Must be a whole number", form.field("size").problem.get());
  }

  @Test
  void anotherSpellingIsNoChange() {
    form.field("weightStep").text.set(" 0.20 ");
    form.field("size").text.set("050");
    assertEquals(0, form.changes().get());
    form.field("size").text.set("51");
    form.field("dale").text.set("true");
    assertEquals(2, form.changes().get());
    assertTrue(form.field("dale").changed.get());
  }

  @Test
  void changesCountAgainstWhatWasFilledIn() {
    form.field("size").text.set("70");
    Values applied = form.values();
    form.fill(applied);
    assertEquals(0, form.changes().get());
    assertFalse(form.field("size").changed.get());
    form.standard();
    assertEquals(1, form.changes().get());
    form.fill(applied);
    assertEquals("70", form.field("size").text.get());
  }

  @Test
  void simulatorCanBlameAField() {
    assertTrue(form.blame("size is 50, more than the limit"));
    assertEquals("Is 50, more than the limit", form.field("size").problem.get());
    assertEquals(1, form.problems().get());
    form.field("size").text.set("40");
    assertEquals(0, form.problems().get());
    assertFalse(form.blame("sizes are wrong"));
  }
}
