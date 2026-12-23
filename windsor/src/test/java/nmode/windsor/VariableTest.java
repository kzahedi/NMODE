package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import nmode.cholsey.Genome;
import nmode.windsor.Variable.Kind;
import java.util.List;
import org.junit.jupiter.api.Test;

class VariableTest {
  private static List<String> names(Genome genome, Kind... kinds) {
    String[] names = NeuronNames.of(genome, null);
    return Variable.all(genome, List.of(kinds)).stream().map(v -> v.name(genome, names)).toList();
  }

  @Test
  void everythingHasAName() {
    assertEquals(
        List.of(
            "Bias of Output 1", "Bias of Output 2", "Weight from Output 1 to itself", "Weight from Output 2 to Output 1",
            "Weight from Output 1 to Output 2"),
        names(Nets.chaos(), Kind.BIAS, Kind.WEIGHT));
    assertEquals(
        List.of("Input 1", "Input 2", "Input 3", "Input 4", "Start of Output 1"),
        names(Nets.controller(), Kind.INPUT, Kind.START));
  }

  @Test
  void changesOnlyItsOwnValue() {
    Genome chaos = Nets.chaos();
    var weight = new Variable(Kind.WEIGHT, 1);
    Genome changed = weight.in(new Variable(Kind.BIAS, 0).in(chaos, -4), 7);
    assertEquals(-4, changed.neurons().getFirst().bias());
    assertEquals(7, weight.value(changed));
    assertEquals(chaos.synapses().getFirst(), changed.synapses().getFirst());
    assertThrows(IllegalArgumentException.class, () -> new Variable(Kind.START, 0).in(chaos, 1));
  }
}
