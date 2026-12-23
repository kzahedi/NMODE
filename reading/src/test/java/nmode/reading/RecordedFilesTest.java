package nmode.reading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.RuleParameters;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.SynapseType;
import nmode.cholsey.Transfer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The files that the original code wrote, against the CSV files beside them. See reference/README.md. */
class RecordedFilesTest {
  private static final Path REFERENCE = Path.of(System.getProperty("reference.dir"));

  static List<Path> networks() throws IOException {
    try (Stream<Path> files = Files.walk(REFERENCE)) {
      return files.filter(f -> f.endsWith("network.xml")).map(Path::getParent).sorted().toList();
    }
  }

  @Test
  void allNetworksAreFound() throws IOException {
    assertEquals(40 + 15 + 4, networks().size());
  }

  @ParameterizedTest
  @MethodSource("networks")
  void networkIsTheSameAsInTheTables(Path folder) throws IOException {
    Genome genome = OldXml.readNetwork(folder.resolve("network.xml"));
    List<Map<String, String>> neurons = table(folder.resolve("neurons.csv"));
    List<Map<String, String>> synapses = table(folder.resolve("synapses.csv"));
    boolean dynamic = neurons.getFirst().get("synapseMode").equals("dynamic");
    assertEquals(dynamic ? SynapseMode.DYNAMIC : SynapseMode.CONVENTIONAL, genome.synapseMode());
    assertEquals(
        neurons.getFirst().get("transfer").equals("tanh") ? Transfer.TANH : Transfer.SIGMOID, genome.transfer());
    if (folder.getParent().endsWith("Empty")) {
      assertEquals("__Emtpy", genome.learningRule());
    } else {
      assertNull(genome.learningRule());
    }

    assertEquals(neurons.size(), genome.neurons().size());
    for (int i = 0; i < neurons.size(); i++) {
      Map<String, String> row = neurons.get(i);
      NeuronGene neuron = genome.neurons().get(i);
      String name = "neuron " + i;
      assertEquals(NeuronType.valueOf(row.get("type").toUpperCase().replace('-', '_')), neuron.type(), name);
      assertEquals(number(row, "bias"), neuron.bias(), name);
      // Bug 2: the old code does not write a negative kappa.
      assertEquals(Math.max(0, number(row, "kappa")), neuron.kappa(), name);
      assertEquals(number(row, "transmitter"), neuron.effectiveTransmitter(), name);
      assertEquals(number(row, "receptor"), neuron.effectiveReceptor(), name);
      RuleParameters parameters =
          row.containsKey("alpha")
              ? new RuleParameters(
                  number(row, "alpha"), number(row, "beta"), number(row, "gamma"), number(row, "delta"),
                  number(row, "my"), number(row, "ny"))
              : RuleParameters.DEFAULT;
      assertEquals(parameters, neuron.parameters(), name);
    }

    assertEquals(synapses.size(), genome.synapses().size());
    for (int i = 0; i < synapses.size(); i++) {
      Map<String, String> row = synapses.get(i);
      SynapseGene synapse = genome.synapses().get(i);
      String name = "synapse " + i;
      assertEquals(Integer.parseInt(row.get("source")), synapse.source(), name);
      assertEquals(Integer.parseInt(row.get("target")), synapse.target(), name);
      assertEquals(
          row.get("type").equals("excitatory") ? SynapseType.EXCITATORY : SynapseType.INHIBITORY, synapse.type(), name);
      assertEquals(number(row, "effective"), genome.weight(synapse), name);
      assertEquals(number(row, "effective"), synapse.strength(), name);
    }
  }

  @Test
  void evolutionIsTheSameAsInTheTable() throws IOException {
    Path file = REFERENCE.resolve("files/evolution.xml");
    var found = new ArrayList<Individual>();
    try (var individuals = OldXml.individuals(file)) {
      individuals.forEach(found::add);
    }
    List<Map<String, String>> rows = table(REFERENCE.resolve("files/evolution.csv"));
    assertEquals(rows.size(), found.size());
    for (int i = 0; i < rows.size(); i++) {
      Map<String, String> row = rows.get(i);
      Individual individual = found.get(i);
      String name = "row " + i;
      assertEquals(Integer.parseInt(row.get("generation")), individual.generation(), name);
      assertEquals(Integer.parseInt(row.get("population")), individual.populationIndex(), name);
      assertEquals("pop" + (individual.populationIndex() + 1), individual.population(), name);
      assertEquals(Integer.parseInt(row.get("index")), individual.index(), name);
      assertEquals(number(row, "outputPerformance"), individual.outputPerformance(), name);
      assertEquals(number(row, "systemPerformance"), individual.systemPerformance(), name);
      assertEquals(Integer.parseInt(row.get("age")), individual.age(), name);
      assertEquals(Integer.parseInt(row.get("neurons")), individual.genome().neurons().size(), name);
      assertEquals(Integer.parseInt(row.get("synapses")), individual.genome().synapses().size(), name);
    }

    // What the table does not have, compared with a plain search in the text.
    String text = Files.readString(file);
    assertEquals(values(text, " PIN"), found.stream().map(i -> (double) i.pin()).toList());
    assertEquals(values(text, "ParentsPIN"), found.stream().map(i -> (double) i.parentPin()).toList());
    List<Double> kappas =
        found.stream().flatMap(i -> i.genome().neurons().stream()).map(NeuronGene::kappa).filter(k -> k != 0).toList();
    assertFalse(kappas.isEmpty());
    assertEquals(values(text, "Kappa"), kappas);
    assertEquals(
        values(text, "Strength"),
        found.stream().flatMap(i -> i.genome().synapses().stream()).map(SynapseGene::strength).toList());
    assertEquals(
        values(text, "Bias"),
        found.stream().flatMap(i -> i.genome().neurons().stream()).map(NeuronGene::bias).toList());
  }

  private static List<Double> values(String text, String attribute) {
    return Pattern.compile(attribute + "=\"([^\"]*)\"")
        .matcher(text)
        .results()
        .map(m -> Double.valueOf(m.group(1)))
        .toList();
  }

  private static double number(Map<String, String> row, String name) {
    return Double.parseDouble(row.get(name));
  }

  private static List<Map<String, String>> table(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file);
    String[] names = lines.getFirst().split(",");
    var rows = new ArrayList<Map<String, String>>();
    for (String line : lines.subList(1, lines.size())) {
      String[] values = line.split(",", -1);
      var row = new HashMap<String, String>();
      for (int i = 0; i < names.length; i++) {
        row.put(names[i], values[i]);
      }
      rows.add(row);
    }
    return rows;
  }
}
