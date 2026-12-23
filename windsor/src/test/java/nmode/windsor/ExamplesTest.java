package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.donnington.Tasks;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ExamplesTest {
  @Test
  void readySettingsAreInTheProgramWithNamesThatDiffer() throws Exception {
    List<String> names = Examples.all(Tasks::named).stream().map(Examples.Example::name).toList();
    assertTrue(names.contains("Pole, 2 segments, without speeds"), names.toString());
    assertTrue(names.size() >= 5, names.toString());
    assertEquals(names.size(), names.stream().collect(Collectors.toSet()).size());
  }

  @Test
  void theyCanBeTypedIntoTheForms() throws Exception {
    for (var example : Examples.all(Tasks::named)) {
      var task = new Form(example.config().task().parameters());
      task.type(example.config().taskSettings());
      assertEquals(example.config().taskSettings().asMap(), task.values().asMap());
      var evolution = new Form(example.config().evolution().parameters());
      evolution.type(example.config().evolution());
      assertEquals(example.config().evolution().asMap(), evolution.values().asMap());
      assertTrue(evolution.changes().get() > 0); // Still compared with the standard.
    }
  }
}
