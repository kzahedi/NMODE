package nmode.reading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.DaleMode;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.ProcessMode;
import nmode.cholsey.RuleParameters;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.SynapseType;
import nmode.cholsey.Transfer;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OldXmlTest {
  /** The neurons are not sorted by type, and every attribute has a value of its own. */
  private static final String NET =
      """
      <Net Transferfunction="sigm" LearningRule="my rule" SynapseMode="dynamic" Properties="0.5, -1.0">
        <Neuron Bias="0.25" TransmitterLevel="-2.0" ReceptorLevel="3.0" Alpha="0.1" Beta="0.2" Gamma="0.3"
            Delta="0.4" My="0.5" Ny="0.6" Kappa="-0.7" Layer="hidden" Process="static" DaleMode="excitatory">
          <Synapse Source="1" Strength="1.5" Process="consistent" SynapseType="excitatory"/>
          <Synapse Source="2" Strength="-2.5" Process="dynamic" SynapseType="inhibitory"/>
        </Neuron>
        <Neuron Bias="0.0" Layer="input" Process="dynamic"></Neuron>
        <Neuron Bias="1.0" Layer="output" Process="consistent">
          <Synapse Source="0" Strength="3.5" Process="static"/>
        </Neuron>
      </Net>
      """;

  private static final String EVOLUTION =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <!DOCTYPE Evolution [
      <!ELEMENT Evolution (Generation+)>
      ]>
      <Evolution>
        <Generation Index="7">
          <Population Name="prey" Index="1">
            <Comment> no comment </Comment>
            <EvoObject Index="0" OutPerf="1.5" SysPerf="NaN" Age="3" PIN="12" ParentsPIN="-1">
      """
          + NET
          + """
            </EvoObject>
            <EvoObject Index="1" OutPerf="1.0" SysPerf="0.5" Age="0">
      """
          + NET
          + """
            </EvoObject>
          </Population>
        </Generation>
      </Evolution>
      """;

  private static final RuleParameters MISSING = new RuleParameters(0, 0, 0, 0, 0.015, 0.015);

  private static final Genome GENOME =
      new Genome(
          Transfer.SIGMOID,
          SynapseMode.DYNAMIC,
          "my rule",
          List.of(0.5, -1.0),
          List.of(
              new NeuronGene(
                  NeuronType.HIDDEN, 0.25, -0.7, -2, 3, new RuleParameters(0.1, 0.2, 0.3, 0.4, 0.5, 0.6),
                  ProcessMode.STATIC, DaleMode.EXCITATORY),
              NeuronGene.of(NeuronType.INPUT).withParameters(MISSING),
              NeuronGene.of(NeuronType.OUTPUT)
                  .withBias(1)
                  .withParameters(MISSING)
                  .withProcess(ProcessMode.CONSISTENT)),
          List.of(
              new SynapseGene(1, 0, 1.5, SynapseType.EXCITATORY, ProcessMode.CONSISTENT),
              new SynapseGene(2, 0, -2.5, SynapseType.INHIBITORY, ProcessMode.DYNAMIC),
              new SynapseGene(0, 2, 3.5, SynapseType.INHIBITORY, ProcessMode.STATIC)));

  @TempDir Path folder;

  @Test
  void keepsTheOrderOfTheFileAndEveryValue() {
    assertEquals(GENOME, OldXml.readNetwork(NET));
  }

  @Test
  void noRuleAndNoPropertiesUnlessTheFileNamesThem() {
    Genome genome = OldXml.readNetwork("<Net Transferfunction='tanh' SynapseMode='conventional'/>");
    assertEquals(Genome.of(Transfer.TANH, List.of(), List.of()), genome);
  }

  @Test
  void findsTheNetworkInsideOfAnEvolution() {
    assertEquals(GENOME, OldXml.readNetwork(EVOLUTION));
  }

  @Test
  void readsIndividuals() throws IOException {
    Path file = folder.resolve("evolution.xml");
    Files.writeString(file, EVOLUTION);
    try (var individuals = OldXml.individuals(file)) {
      assertEquals(
          List.of(
              new Individual(7, "prey", 1, 0, 1.5, Double.NaN, 3, 12, -1, GENOME),
              new Individual(7, "prey", 1, 1, 1, 0.5, 0, -1, -1, GENOME)),
          individuals.toList());
    }
  }

  /** The source of this stream never ends, so this works only if nothing is read ahead or collected. */
  @Test
  void readsOneIndividualAtATime() {
    int start = EVOLUTION.indexOf("  <Generation");
    int end = EVOLUTION.indexOf("</Evolution>");
    var endless =
        new Reader() {
          private String part = EVOLUTION.substring(0, start);
          private int next;
          private boolean closed;

          @Override
          public int read(char[] target, int offset, int length) {
            if (next == part.length()) {
              part = EVOLUTION.substring(start, end);
              next = 0;
            }
            int count = Math.min(length, part.length() - next);
            part.getChars(next, next + count, target, offset);
            next += count;
            return count;
          }

          @Override
          public void close() {
            closed = true;
          }
        };
    try (var individuals = OldXml.individuals(endless, "")) {
      assertEquals(20_000, individuals.limit(20_000).filter(i -> i.genome().equals(GENOME)).count());
    }
    assertTrue(endless.closed);
  }

  /** The original program writes the end only when it is closed properly. */
  @Test
  void aFileWithoutEndGivesWhatIsComplete() {
    String text = EVOLUTION.substring(0, EVOLUTION.lastIndexOf("<Synapse"));
    var found = new ArrayList<Individual>();
    try (var individuals = OldXml.individuals(new StringReader(text), "run.xml, ")) {
      var e = assertThrows(FileFormatException.class, () -> individuals.forEach(found::add));
      assertTrue(e.getMessage().startsWith("run.xml, line "), e.getMessage());
    }
    assertEquals(1, found.size());
  }

  /** The old program wrote names in the encoding of the machine, whatever the first line says. */
  @Test
  void lettersInAnotherEncodingDoNotStopTheReader() throws IOException {
    Path file = folder.resolve("latin1.xml");
    Files.write(file, EVOLUTION.replace("prey", "Käfer").getBytes(StandardCharsets.ISO_8859_1));
    try (var individuals = OldXml.individuals(file)) {
      assertEquals(List.of("K\uFFFDfer", "K\uFFFDfer"), individuals.map(Individual::population).toList());
    }
  }

  @Test
  void doesNotOpenOtherFiles() throws IOException {
    Path secret = folder.resolve("secret.txt");
    Files.writeString(secret, "secret");
    String grammar =
        """
        <!DOCTYPE Evolution [
        <!ENTITY %% outside SYSTEM "%s">
        %%outside;
        <!ENTITY secret SYSTEM "%s">
        ]>
        """
            .formatted(folder.resolve("missing.dtd").toUri(), secret.toUri());
    assertEquals(GENOME, OldXml.readNetwork(grammar + NET));
    String using = EVOLUTION.substring(EVOLUTION.indexOf("<Evolution>")).replace("no comment", "&secret;");
    var e =
        assertThrows(
            FileFormatException.class, () -> OldXml.individuals(new StringReader(grammar + using), "").toList());
    assertTrue(e.getMessage().contains("\"secret\" was referenced, but not declared"), e.getMessage());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      textBlock =
          """
          Layer="hidden"          | Layer="Hidden"     | line 12: Layer: "Hidden" is not one of [hidden, input, output, read-buffer]
          Layer="hidden"          | ``                 | line 12: <Neuron> has no Layer
          Bias="0.25"             | ``                 | line 12: <Neuron> has no Bias
          Bias="0.25"             | Bias="0,25"        | Bias: "0,25" is not a number
          Bias="0.25"             | Bias="NaN"         | Bias: must be a number, not NaN
          Kappa="-0.7"            | Kappa=""           | Kappa: "" is not a number
          DaleMode="excitatory"   | DaleMode="both"    | DaleMode: "both" is not one of
          0.5, -1.0               | 0.5,,1.0           | Properties: "" is not a number
          Transferfunction="sigm" | ``                 | <Net> has no Transferfunction
          Source="1"              | Source="1.0"       | line 13: Source: "1.0" is not a whole number
          Source="1"              | Source="3"         | Synapse 0 connects neuron 3 to neuron 0, but there are only 3 neurons
          <Synapse Source="1"     | <Synaps Source="1" | line 13: unexpected <Synaps>
          Process="static"/>      | Process="static">  | line 19
          Strength="1.5"          | ``                 | <Synapse> has no Strength
          SynapseType="excitatory"| SynapseType="x"    | SynapseType: "x" is not one of [excitatory, inhibitory]
          Age="3"                 | Age="old"          | line 9: Age: "old" is not a whole number
          OutPerf="1.5"           | ``                 | line 9: <EvoObject> has no OutPerf
          <Generation Index="7">  | <Generation>       | line 6: <Generation> has no Index
          """)
  void mistakesAreNamedWithTheirPlace(String right, String wrong, String message) {
    assertTrue(EVOLUTION.contains(right), right);
    String text = EVOLUTION.replace(right, wrong == null ? "" : wrong);
    var e =
        assertThrows(
            FileFormatException.class, () -> OldXml.individuals(new StringReader(text), "old.xml, ").toList());
    assertTrue(e.getMessage().startsWith("old.xml, line ") && e.getMessage().contains(message), e.getMessage());
  }

  @Test
  void otherFilesAreRefused() {
    String empty = EVOLUTION.replace(NET, "");
    String twice = EVOLUTION.replace(NET, NET + NET);
    String outside = "<Evolution>" + NET + "</Evolution>";
    for (String text : List.of("", "text", "{}", "<VisualNet/>", NET, outside, empty, twice)) {
      assertThrows(
          FileFormatException.class, () -> OldXml.individuals(new StringReader(text), "").toList(), text);
    }
    for (String text : List.of("", "text", "{}", "<VisualNet/>", empty, NET.replace("</Net>", ""))) {
      assertThrows(FileFormatException.class, () -> OldXml.readNetwork(text), text);
    }
    assertThrows(NoSuchFileException.class, () -> OldXml.readNetwork(folder.resolve("missing.xml")));
    assertThrows(NoSuchFileException.class, () -> OldXml.individuals(folder.resolve("missing.xml")));
    // A folder can be opened, but not read.
    assertThrows(IOException.class, () -> OldXml.readNetwork(folder));
  }
}
