package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NetworkLayoutTest {
  private static Genome network(int inputs, int outputs, int hidden, int buffers) {
    var neurons = new ArrayList<NeuronGene>();
    neurons.addAll(Collections.nCopies(hidden, NeuronGene.of(NeuronType.HIDDEN)));
    neurons.addAll(Collections.nCopies(inputs, NeuronGene.of(NeuronType.INPUT)));
    neurons.addAll(Collections.nCopies(outputs, NeuronGene.of(NeuronType.OUTPUT)));
    neurons.addAll(Collections.nCopies(buffers, NeuronGene.of(NeuronType.READ_BUFFER)));
    return Genome.of(Transfer.TANH, neurons, List.of());
  }

  @ParameterizedTest
  @CsvSource({"4,1,0,0", "4,1,1,0", "8,1,3,2", "22,2,10,0", "2,1,11,0", "4,1,40,0", "4,1,100,0", "0,1,0,0", "0,0,7,0"})
  void neuronsStayInsideAndApart(int inputs, int outputs, int hidden, int buffers) {
    Genome genome = network(inputs, outputs, hidden, buffers);
    NetworkLayout places = NetworkLayout.of(genome, 400, 300, 80, 60, 20, 17);
    int n = genome.neurons().size();
    for (int i = 0; i < n; i++) {
      double r = places.radius()[i];
      assertTrue(r >= 2 && r <= 17);
      assertTrue(places.x()[i] >= r && places.x()[i] <= 400 - r && places.y()[i] >= r && places.y()[i] <= 300 - r);
      for (int j = 0; j < i; j++) {
        double distance = Math.hypot(places.x()[i] - places.x()[j], places.y()[i] - places.y()[j]);
        assertTrue(distance >= r + places.radius()[j] - 1e-9, i + " and " + j + ": " + distance);
      }
    }
  }

  @Test
  void onlyFewHiddenNeuronsHaveRoomForNames() {
    assertTrue(NetworkLayout.of(network(4, 1, 4, 0), 400, 380, 80, 60, 20, 17).roomForNames());
    assertTrue(NetworkLayout.of(network(4, 1, 10, 0), 400, 380, 80, 60, 20, 17).roomForNames());
    assertFalse(NetworkLayout.of(network(4, 1, 10, 0), 400, 200, 80, 60, 20, 17).roomForNames());
    assertFalse(NetworkLayout.of(network(4, 1, 29, 0), 400, 380, 80, 60, 20, 17).roomForNames());
  }

  @Test
  void namesFollowTheTypeAndNotTheOrder() {
    assertEquals(
        List.of("Hidden 1", "Hidden 2", "Input 1", "Output 1", "Buffer 1"),
        List.of(NeuronNames.of(network(1, 1, 2, 1), null)));
    var spec = new Lab().create(new nmode.donnington.Values(new Lab().parameters(), java.util.Map.of())).spec();
    assertEquals(List.of("Light", "Wheel"), List.of(NeuronNames.of(network(1, 1, 0, 0), spec)));
    assertEquals(List.of("Input 1", "Input 2", "Output 1"), List.of(NeuronNames.of(network(2, 1, 0, 0), spec)));
  }
}
