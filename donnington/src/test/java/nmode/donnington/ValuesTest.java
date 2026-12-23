package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class ValuesTest {
  private static final List<Parameter> PARAMETERS =
      List.of(
          Parameter.whole("count", "A count", 1, 10, 3),
          Parameter.number("size", "A size", -1, 1, 0.5),
          Parameter.onOff("loud", "Makes noise", false),
          Parameter.text("title", "Any text", "none"));

  @Test
  void standardsCountIfNothingIsGiven() {
    var values = new Values(PARAMETERS, Map.of("count", "7"));
    assertEquals(7, values.whole("count"));
    assertEquals(0.5, values.number("size"));
    assertFalse(values.on("loud"));
    assertEquals("none", values.text("title"));
    assertEquals(values, new Values(PARAMETERS, values.asMap()));
  }

  @Test
  void withMakesAChangedCopy() {
    var values = new Values(PARAMETERS, Map.of());
    assertTrue(values.with("loud", "true").on("loud"));
    assertFalse(values.on("loud"));
    assertThrows(IllegalArgumentException.class, () -> values.with("size", "2"));
  }

  @ParameterizedTest
  @CsvSource({
    "count, 0", "count, 11", "count, 2.5", "count, many", "size, 1.01", "size, NaN", "size, ''", "loud, yes", "cuont, 3"
  })
  void mistakesNameTheSetting(String name, String value) {
    var e = assertThrows(IllegalArgumentException.class, () -> new Values(PARAMETERS, Map.of(name, value)));
    assertTrue(e.getMessage().contains(name), e.getMessage());
  }

  static List<Task> tasks() {
    return Tasks.all();
  }

  /** Every standard must be a value that the task itself accepts, and every setting needs a text for the window. */
  @ParameterizedTest
  @MethodSource("tasks")
  void tasksAreComplete(Task task) {
    assertEquals(task, Tasks.named(task.name()));
    assertFalse(task.description().isBlank());
    var names = new HashSet<String>();
    for (Parameter p : task.parameters()) {
      assertTrue(names.add(p.name()), "twice: " + p.name());
      assertFalse(p.description().isBlank(), p.name());
    }
    new Values(task.parameters(), Map.of());
  }

  @Test
  void unknownTaskIsReported() {
    var e = assertThrows(IllegalArgumentException.class, () -> Tasks.named("polo"));
    assertTrue(e.getMessage().contains("pole"), e.getMessage());
  }
}
