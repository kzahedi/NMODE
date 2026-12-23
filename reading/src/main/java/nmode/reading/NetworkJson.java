package nmode.reading;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.util.MinimalPrettyPrinter;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.RuleParameters;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Genomes as JSON, complete and exact. One line per neuron and per synapse.
 *
 * <p>Every field is written and every field must be there when reading. So a misspelled field is an error and never
 * becomes a silent default. The only exception is the "id" of a neuron, which is there for people: synapses refer to
 * neurons by their position in the list.
 */
public final class NetworkJson {
  private static final String FORMAT = "nmode-network";
  /** From the days when this program was called ISEE. The contents are the same. */
  private static final String OLD_FORMAT = "isee-network";
  private static final int VERSION = 1;
  private static final Words<Transfer> TRANSFER =
      new Words<>(Map.of("tanh", Transfer.TANH, "sigmoid", Transfer.SIGMOID));

  private static final JsonMapper MAPPER =
      JsonMapper.builder()
          .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .build();

  private NetworkJson() {}

  /** For putting a genome into another JSON file. */
  public static ObjectNode toNode(Genome genome) {
    ObjectNode node = JsonNodeFactory.instance.objectNode();
    node.put("format", FORMAT);
    node.put("version", VERSION);
    node.put("transfer", TRANSFER.word(genome.transfer()));
    node.put("synapseMode", Words.SYNAPSE_MODE.word(genome.synapseMode()));
    node.put("learningRule", genome.learningRule());
    ArrayNode properties = node.putArray("properties");
    for (double value : genome.properties()) {
      properties.add(value);
    }
    ArrayNode neurons = node.putArray("neurons");
    for (NeuronGene n : genome.neurons()) {
      RuleParameters p = n.parameters();
      neurons
          .addObject()
          .put("id", neurons.size() - 1)
          .put("type", Words.NEURON_TYPE.word(n.type()))
          .put("bias", n.bias())
          .put("kappa", n.kappa())
          .put("transmitter", n.transmitter())
          .put("receptor", n.receptor())
          .put("alpha", p.alpha())
          .put("beta", p.beta())
          .put("gamma", p.gamma())
          .put("delta", p.delta())
          .put("my", p.my())
          .put("ny", p.ny())
          .put("process", Words.PROCESS.word(n.process()))
          .put("dale", Words.DALE.word(n.dale()));
    }
    ArrayNode synapses = node.putArray("synapses");
    for (SynapseGene s : genome.synapses()) {
      synapses
          .addObject()
          .put("source", s.source())
          .put("target", s.target())
          .put("strength", s.strength())
          .put("type", Words.SYNAPSE_TYPE.word(s.type()))
          .put("process", Words.PROCESS.word(s.process()));
    }
    return node;
  }

  public static String toText(Genome genome) {
    var fields = new ArrayList<String>();
    for (var field : toNode(genome).properties()) {
      JsonNode value = field.getValue();
      String text = line(value);
      if (value.isArray() && value.path(0).isObject()) {
        var lines = new ArrayList<String>();
        value.forEach(element -> lines.add("    " + line(element)));
        text = "[\n" + String.join(",\n", lines) + "\n  ]";
      }
      fields.add("  \"" + field.getKey() + "\": " + text);
    }
    return "{\n" + String.join(",\n", fields) + "\n}\n";
  }

  public static void write(Genome genome, Path file) throws IOException {
    Files.writeString(file, toText(genome));
  }

  /** @throws FileFormatException if this is not a complete network */
  public static Genome fromNode(JsonNode node) {
    var network = new Fields(node, "");
    String format = node.path("format").asText();
    if (!format.equals(FORMAT) && !format.equals(OLD_FORMAT)) {
      throw new FileFormatException("Not a network: \"format\" must be \"" + FORMAT + "\"");
    }
    int version = network.integer("version");
    if (version != VERSION) {
      throw new FileFormatException(
          "This is version %d of the format, but this program knows only version %d".formatted(version, VERSION));
    }
    network.allow(
        Set.of("format", "version", "transfer", "synapseMode", "learningRule", "properties", "neurons", "synapses"));
    var properties = new ArrayList<Double>();
    List<JsonNode> values = network.list("properties");
    for (int i = 0; i < values.size(); i++) {
      properties.add(number(values.get(i), "properties[" + i + "]"));
    }
    var neurons = new ArrayList<NeuronGene>();
    for (JsonNode neuron : network.list("neurons")) {
      neurons.add(neuron(neuron, neurons.size()));
    }
    var synapses = new ArrayList<SynapseGene>();
    for (JsonNode synapse : network.list("synapses")) {
      synapses.add(synapse(synapse, synapses.size()));
    }
    try {
      return new Genome(
          network.word("transfer", TRANSFER),
          network.word("synapseMode", Words.SYNAPSE_MODE),
          network.get("learningRule").isNull() ? null : network.text("learningRule"),
          properties,
          neurons,
          synapses);
    } catch (IllegalArgumentException e) {
      throw new FileFormatException(e.getMessage(), e);
    }
  }

  /** @throws FileFormatException if this is not a complete network */
  public static Genome fromText(String text) {
    try {
      return fromNode(MAPPER.readTree(text));
    } catch (JsonProcessingException e) {
      var place = e.getLocation();
      String where = place == null ? "" : "line %d, column %d: ".formatted(place.getLineNr(), place.getColumnNr());
      throw new FileFormatException(where + e.getOriginalMessage(), e);
    }
  }

  /** @throws FileFormatException if this is not a complete network */
  public static Genome read(Path file) throws IOException {
    try {
      return fromText(Files.readString(file));
    } catch (CharacterCodingException e) {
      throw new FileFormatException(file + ": not a text file in UTF-8", e);
    } catch (FileFormatException e) {
      throw new FileFormatException(file + ": " + e.getMessage(), e);
    }
  }

  private static NeuronGene neuron(JsonNode node, int index) {
    var n = new Fields(node, "neurons[" + index + "]");
    n.allow(
        Set.of(
            "id", "type", "bias", "kappa", "transmitter", "receptor", "alpha", "beta", "gamma", "delta", "my", "ny",
            "process", "dale"));
    // Someone who edits a file by hand and trusts a wrong id would connect the wrong neurons.
    if (node.has("id") && n.integer("id") != index) {
      throw new FileFormatException(n.path("id") + ": must be " + index + ", the position in the list");
    }
    return new NeuronGene(
        n.word("type", Words.NEURON_TYPE),
        n.number("bias"),
        n.number("kappa"),
        n.number("transmitter"),
        n.number("receptor"),
        new RuleParameters(
            n.number("alpha"), n.number("beta"), n.number("gamma"), n.number("delta"), n.number("my"), n.number("ny")),
        n.word("process", Words.PROCESS),
        n.word("dale", Words.DALE));
  }

  private static SynapseGene synapse(JsonNode node, int index) {
    var s = new Fields(node, "synapses[" + index + "]");
    s.allow(Set.of("source", "target", "strength", "type", "process"));
    return new SynapseGene(
        s.integer("source"),
        s.integer("target"),
        s.number("strength"),
        s.word("type", Words.SYNAPSE_TYPE),
        s.word("process", Words.PROCESS));
  }

  private static double number(JsonNode node, String where) {
    // Too large numbers are read as infinite.
    if (!node.isNumber() || !Double.isFinite(node.doubleValue())) {
      throw new FileFormatException(where + ": must be a number, not " + node);
    }
    return node.doubleValue();
  }

  private static String line(JsonNode node) {
    try {
      return MAPPER.writer(new OneLine()).writeValueAsString(node);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The fields of one JSON object, with messages that say where it is. */
  private record Fields(JsonNode node, String where) {
    Fields {
      if (!node.isObject()) {
        throw new FileFormatException((where.isEmpty() ? "The network" : where) + " must be an object { }");
      }
    }

    String path(String name) {
      return where.isEmpty() ? name : where + "." + name;
    }

    void allow(Set<String> names) {
      for (var field : node.properties()) {
        if (!names.contains(field.getKey())) {
          throw new FileFormatException(path(field.getKey()) + ": unknown field");
        }
      }
    }

    JsonNode get(String name) {
      JsonNode value = node.get(name);
      if (value == null) {
        throw new FileFormatException(path(name) + ": missing");
      }
      return value;
    }

    double number(String name) {
      return NetworkJson.number(get(name), path(name));
    }

    int integer(String name) {
      JsonNode value = get(name);
      if (!value.isIntegralNumber() || !value.canConvertToInt()) {
        throw new FileFormatException(path(name) + ": must be a whole number, not " + value);
      }
      return value.intValue();
    }

    String text(String name) {
      JsonNode value = get(name);
      if (!value.isTextual()) {
        throw new FileFormatException(path(name) + ": must be a text, not " + value);
      }
      return value.textValue();
    }

    <E> E word(String name, Words<E> words) {
      try {
        return words.meaning(text(name));
      } catch (IllegalArgumentException e) {
        throw new FileFormatException(path(name) + ": " + e.getMessage(), e);
      }
    }

    List<JsonNode> list(String name) {
      JsonNode value = get(name);
      if (!value.isArray()) {
        throw new FileFormatException(path(name) + ": must be a list [ ]");
      }
      return value.valueStream().toList();
    }
  }

  /** Spaces between the fields, but no line breaks. */
  private static final class OneLine extends MinimalPrettyPrinter {
    private static final long serialVersionUID = 1;

    @Override
    public void writeObjectFieldValueSeparator(JsonGenerator g) throws IOException {
      g.writeRaw(": ");
    }

    @Override
    public void writeObjectEntrySeparator(JsonGenerator g) throws IOException {
      g.writeRaw(", ");
    }

    @Override
    public void writeArrayValueSeparator(JsonGenerator g) throws IOException {
      g.writeRaw(", ");
    }
  }
}
