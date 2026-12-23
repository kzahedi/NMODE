package isee.reading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import isee.cholsey.DaleMode;
import isee.cholsey.Genome;
import isee.cholsey.NeuronGene;
import isee.cholsey.NeuronType;
import isee.cholsey.ProcessMode;
import isee.cholsey.RuleParameters;
import isee.cholsey.SynapseGene;
import isee.cholsey.SynapseMode;
import isee.cholsey.SynapseType;
import isee.cholsey.Transfer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NetworkJsonTest {
  private static final JsonMapper MAPPER = new JsonMapper();

  /** The format itself. If this test fails, files that people have saved can no longer be read. */
  private static final String TEXT =
      """
      {
        "format": "isee-network",
        "version": 1,
        "transfer": "sigmoid",
        "synapseMode": "dynamic",
        "learningRule": "__Emtpy",
        "properties": [0.5, -0.0],
        "neurons": [
          {"id": 0, "type": "input", "bias": 0.0, "kappa": 0.0, "transmitter": 0.0, "receptor": 0.0, "alpha": 1.0, "beta": 0.01, "gamma": 0.01, "delta": 0.02, "my": 0.015, "ny": 0.015, "process": "dynamic", "dale": "undefined"},
          {"id": 1, "type": "read-buffer", "bias": -1.25, "kappa": -0.5, "transmitter": 0.0, "receptor": -3.0, "alpha": 1.0, "beta": 2.0, "gamma": 3.0, "delta": 4.0, "my": 5.0, "ny": 6.0, "process": "consistent", "dale": "inhibitory"}
        ],
        "synapses": [
          {"source": 0, "target": 1, "strength": 0.1, "type": "excitatory", "process": "static"}
        ]
      }
      """;

  private static final Genome GENOME =
      new Genome(
          Transfer.SIGMOID,
          SynapseMode.DYNAMIC,
          "__Emtpy",
          List.of(0.5, -0.0),
          List.of(
              NeuronGene.of(NeuronType.INPUT),
              new NeuronGene(
                  NeuronType.READ_BUFFER, -1.25, -0.5, 0, -3, new RuleParameters(1, 2, 3, 4, 5, 6),
                  ProcessMode.CONSISTENT, DaleMode.INHIBITORY)),
          List.of(new SynapseGene(0, 1, 0.1, SynapseType.EXCITATORY, ProcessMode.STATIC)));

  @TempDir Path folder;

  @Test
  void theFormatStaysAsItIs() {
    assertEquals(TEXT, NetworkJson.toText(GENOME));
    assertEquals(GENOME, NetworkJson.fromText(TEXT));
  }

  /** Records compare doubles by their bits, so equal means exact. */
  @Test
  void randomGenomesComeBackExactly() throws IOException {
    var random = new Random(1);
    for (int i = 0; i < 1000; i++) {
      Genome genome = Genomes.random(random);
      assertEquals(genome, NetworkJson.fromText(NetworkJson.toText(genome)));
    }
  }

  @Test
  void extremeNumbersComeBackExactly() {
    double[] values = {
      Double.MIN_VALUE, -Double.MIN_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -0.0, 0.1 + 0.2, 1e-300, 1e16, 1 / 3.0
    };
    for (double v : values) {
      var neuron =
          new NeuronGene(
              NeuronType.HIDDEN, v, v, v, v, new RuleParameters(v, v, v, v, v, v), ProcessMode.STATIC,
              DaleMode.EXCITATORY);
      var genome =
          new Genome(
              Transfer.TANH, SynapseMode.CONVENTIONAL, null, List.of(v), List.of(neuron),
              List.of(SynapseGene.of(0, 0, v)));
      assertEquals(genome, NetworkJson.fromText(NetworkJson.toText(genome)));
    }
  }

  @Test
  void specialGenomesComeBack() {
    var empty = Genome.of(Transfer.TANH, List.of(), List.of());
    assertEquals(empty, NetworkJson.fromText(NetworkJson.toText(empty)));
    var oddRule = GENOME.withLearningRule(" \"Käfer\"\n\\ ");
    assertEquals(oddRule, NetworkJson.fromText(NetworkJson.toText(oddRule)));
  }

  @Test
  void filesComeBack() throws IOException {
    Path file = folder.resolve("network.json");
    var genome = GENOME.withLearningRule("Käfer");
    NetworkJson.write(genome, file);
    assertEquals(genome, NetworkJson.read(file));
  }

  @Test
  void canBePartOfAnotherFile() throws IOException {
    ObjectNode run = MAPPER.createObjectNode();
    run.putArray("population").addObject().put("fitness", 1.5).set("network", NetworkJson.toNode(GENOME));
    var read = MAPPER.readTree(MAPPER.writeValueAsString(run));
    assertEquals(GENOME, NetworkJson.fromNode(read.at("/population/0/network")));
  }

  @Test
  void wholeNumbersNeedNoPoint() {
    assertEquals(GENOME, NetworkJson.fromText(TEXT.replace("\"beta\": 2.0", "\"beta\": 2")));
  }

  @Test
  void idsAreOptional() {
    assertEquals(GENOME, NetworkJson.fromText(TEXT.replaceAll("\"id\": ., ", "")));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      textBlock =
          """
          "isee-network"           | "something"                | "format" must be "isee-network"
          "version": 1             | "version": 2               | version 2 of the format, but this program knows only version 1
          "version": 1             | "version": "1"             | version: must be a whole number, not "1"
          "transfer": "sigmoid"    | "transfer": "relu"         | transfer: "relu" is not one of [sigmoid, tanh]
          "transfer": "sigmoid",   | ``                         | transfer: missing
          "learningRule"           | "learningrule"             | learningrule: unknown field
          "learningRule": "__Emtpy"| "learningRule": 3          | learningRule: must be a text, not 3
          [0.5, -0.0]              | [0.5, null]                | properties[1]: must be a number, not null
          [0.5, -0.0]              | 0.5                        | properties: must be a list
          "kappa": -0.5            | "kappa": "-0.5"            | neurons[1].kappa: must be a number, not "-0.5"
          "kappa": -0.5            | "kapa": -0.5               | neurons[1].kapa: unknown field
          "kappa": -0.5,           | ``                         | neurons[1].kappa: missing
          "bias": -1.25            | "bias": 1e999              | neurons[1].bias: must be a number
          "id": 1                  | "id": 2                    | neurons[1].id: must be 1, the position in the list
          "consistent"             | "Consistent"               | neurons[1].process: "Consistent" is not one of [consistent, dynamic, static]
          "source": 0              | "source": 0.5              | synapses[0].source: must be a whole number, not 0.5
          "target": 1              | "target": 2                | Synapse 0 connects neuron 0 to neuron 2
          "source": 0, "target": 1 | "source": 0, "source": 1   | line 13, column
          "synapses": [            | "synapses": [ 5,           | synapses[0] must be an object
          "synapses": [            | "synapses": {              | line 13, column
          """)
  void mistakesAreNamedWithTheirPlace(String right, String wrong, String message) {
    assertTrue(TEXT.contains(right), right);
    String text = TEXT.replace(right, wrong);
    var e = assertThrows(FileFormatException.class, () -> NetworkJson.fromText(text));
    assertTrue(e.getMessage().contains(message), e.getMessage());
  }

  @Test
  void brokenFilesAreNamed() throws IOException {
    Path file = folder.resolve("broken.json");
    for (String text : new String[] {"", "[]", "null", TEXT.substring(0, 300), TEXT + "{}"}) {
      Files.writeString(file, text);
      var e = assertThrows(FileFormatException.class, () -> NetworkJson.read(file));
      assertTrue(e.getMessage().startsWith(file + ": "), e.getMessage());
    }
    Files.write(file, TEXT.replace("Emtpy", "Käfer").getBytes(StandardCharsets.ISO_8859_1));
    var e = assertThrows(FileFormatException.class, () -> NetworkJson.read(file));
    assertTrue(e.getMessage().contains("UTF-8"), e.getMessage());
  }

  @Test
  void numbersThatJsonCannotWriteAreRefused() {
    var genome =
        new Genome(Transfer.TANH, SynapseMode.CONVENTIONAL, null, List.of(Double.NaN), List.of(), List.of());
    assertThrows(IllegalArgumentException.class, () -> NetworkJson.toText(genome));
  }
}
