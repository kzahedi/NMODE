package nmode.reading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class GmlTest {
  @Test
  void everyNeuronHasANodeAndEverySynapseAnEdge() {
    var random = new Random(2);
    for (int n = 0; n < 200; n++) {
      Genome genome = Genomes.random(random);
      String gml = Gml.toGml(genome);
      List<Integer> ids = numbers(gml, "id").stream().map(Double::intValue).toList();
      assertEquals(genome.neurons().size(), ids.size());
      for (int i = 0; i < genome.neurons().size(); i++) {
        assertTrue(ids.contains(i));
        assertEquals(genome.neurons().get(i).bias(), numbers(gml, "bias").get(ids.indexOf(i)));
        assertEquals(genome.neurons().get(i).kappa(), numbers(gml, "kappa").get(ids.indexOf(i)));
      }
      assertEquals(genome.synapses().stream().map(s -> (double) s.source()).toList(), numbers(gml, "source"));
      assertEquals(genome.synapses().stream().map(s -> (double) s.target()).toList(), numbers(gml, "target"));
      assertEquals(genome.synapses().stream().map(genome::weight).toList(), numbers(gml, "weight"));
      assertTrue(numbers(gml, "width").stream().allMatch(w -> w >= 1 && w <= 5));
      assertEquals(gml.chars().filter(c -> c == '[').count(), gml.chars().filter(c -> c == ']').count());

      List<Double> x = numbers(gml, "x");
      List<Double> y = numbers(gml, "y");
      var places = new HashSet<List<Double>>();
      for (int i = 0; i < x.size(); i++) {
        assertTrue(places.add(List.of(x.get(i), y.get(i))), "two neurons at the same place");
      }
    }
  }

  @Test
  void colourShowsTheSignAndWidthTheStrength() {
    var neurons = List.of(NeuronGene.of(NeuronType.INPUT), NeuronGene.of(NeuronType.OUTPUT));
    String gml =
        Gml.toGml(
            Genome.of(
                Transfer.TANH, neurons,
                List.of(SynapseGene.of(0, 1, 2), SynapseGene.of(1, 1, -1), SynapseGene.of(1, 0, 0))));
    assertEquals(List.of(5.0, 3.0, 1.0), numbers(gml, "width"));
    String edges = gml.substring(gml.indexOf("edge"));
    assertTrue(edges.indexOf("#C0392B") < edges.indexOf("#2E6DA4"));
    assertTrue(edges.indexOf("#2E6DA4") < edges.indexOf("#999999"));
    assertFalse(gml.contains("multigraph"));
  }

  @Test
  void parallelSynapsesNeedAMultigraph() {
    var neurons = List.of(NeuronGene.of(NeuronType.OUTPUT));
    var twice = List.of(SynapseGene.of(0, 0, 0), SynapseGene.of(0, 0, 0));
    String gml = Gml.toGml(Genome.of(Transfer.TANH, neurons, twice));
    assertTrue(gml.contains("multigraph 1"));
    assertEquals(List.of(1.0, 1.0), numbers(gml, "width"));
  }

  private static List<Double> numbers(String gml, String key) {
    var values = new ArrayList<Double>();
    Pattern.compile("(?m)^ +" + key + " (\\S+)$")
        .matcher(gml)
        .results()
        .forEach(m -> values.add(Double.valueOf(m.group(1))));
    return values;
  }
}
