package nmode.cholsey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads what was recorded from the original code, see reference/README.md. */
final class Recorded {
  private Recorded() {}

  static List<Path> folders(String name) throws IOException {
    try (var all = Files.list(Path.of(System.getProperty("reference.dir"), name))) {
      return all.filter(Files::isDirectory).sorted().toList();
    }
  }

  static List<Map<String, String>> table(Path file) throws IOException {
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

  static double number(Map<String, String> row, String name) {
    return Double.parseDouble(row.get(name));
  }

  static Genome genome(Path folder, String rule) throws IOException {
    var neurons = new ArrayList<NeuronGene>();
    List<Map<String, String>> rows = table(folder.resolve("neurons.csv"));
    for (var row : rows) {
      NeuronGene neuron =
          NeuronGene.of(NeuronType.valueOf(row.get("type").toUpperCase().replace('-', '_')))
              .withBias(number(row, "bias"))
              .withKappa(number(row, "kappa"))
              .withLevels(number(row, "transmitter"), number(row, "receptor"));
      if (row.containsKey("alpha")) {
        neuron =
            neuron.withParameters(
                new RuleParameters(
                    number(row, "alpha"),
                    number(row, "beta"),
                    number(row, "gamma"),
                    number(row, "delta"),
                    number(row, "my"),
                    number(row, "ny")));
      }
      neurons.add(neuron);
    }
    var synapses = new ArrayList<SynapseGene>();
    for (var row : table(folder.resolve("synapses.csv"))) {
      synapses.add(
          SynapseGene.of(
                  Integer.parseInt(row.get("source")),
                  Integer.parseInt(row.get("target")),
                  number(row, "strength"))
              .withType(row.get("type").equals("excitatory") ? SynapseType.EXCITATORY : SynapseType.INHIBITORY));
    }
    return new Genome(
        rows.getFirst().get("transfer").equals("tanh") ? Transfer.TANH : Transfer.SIGMOID,
        SynapseMode.valueOf(rows.getFirst().get("synapseMode").toUpperCase()),
        rule,
        List.of(),
        neurons,
        synapses);
  }
}
