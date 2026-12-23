package nmode.reading;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Reads the modules in the files of the first NMODE (2015-2017): the configuration and the population of a generation. */
public final class NmodeXml {
  /**
   * @param copyOf name of the module that is built in here once more, or null
   * @param mirrored whether the copy is mirrored
   */
  public record Module(String name, String copyOf, boolean mirrored, List<Node> nodes, List<Edge> edges) {}

  /**
   * @param type sensor, actuator, input, output, hidden or connector
   * @param label for a connector "module/label" of the neuron that it stands for
   * @param transfer id, tanh or sigm
   */
  public record Node(String type, String label, String transfer, double bias, double x, double y, double z) {}

  /** Both ends are labels in the same module. */
  public record Edge(String source, String destination, double weight) {}

  /** @param fitness not a number if the file has none */
  public record Individual(String id, double fitness, List<Module> modules) {}

  /** @param configuration the modules that the evolution began with */
  public record Contents(List<Module> configuration, List<Individual> population) {}

  private NmodeXml() {}

  /** @throws FileFormatException if this is not a file of NMODE */
  public static Contents read(Path file) throws IOException {
    try (InputStream in = Files.newInputStream(file)) {
      XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
      // So that a file cannot make this program open another one.
      factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
      factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
      XMLStreamReader xml = factory.createXMLStreamReader(in);
      try {
        return new Parser(xml).contents();
      } catch (XMLStreamException | IllegalArgumentException e) {
        throw new FileFormatException(
            "%s, line %d: %s".formatted(file, xml.getLocation().getLineNumber(), e.getMessage()), e);
      }
    } catch (XMLStreamException e) {
      throw new FileFormatException(file + ": " + e.getMessage(), e);
    }
  }

  private static final class Parser {
    private final XMLStreamReader xml;
    private final List<Module> configuration = new ArrayList<>();
    private final List<Individual> population = new ArrayList<>();
    private List<Module> modules = configuration;

    Parser(XMLStreamReader xml) {
      this.xml = xml;
    }

    Contents contents() throws XMLStreamException {
      boolean known = false;
      while (xml.hasNext()) {
        if (xml.next() != XMLStreamConstants.START_ELEMENT) {
          continue;
        }
        switch (xml.getLocalName()) {
          case "configuration" -> {
            known = true;
            modules = configuration;
          }
          case "individual" -> {
            known = true;
            modules = new ArrayList<>();
            String fitness = xml.getAttributeValue(null, "fitness");
            population.add(
                new Individual(
                    text("id"), fitness == null || fitness.isBlank() ? Double.NaN : Double.parseDouble(fitness), modules));
          }
          case "module" -> modules.add(module());
          default -> {}
        }
      }
      if (!known) {
        throw new IllegalArgumentException("not a file of NMODE: it has neither a configuration nor individuals");
      }
      return new Contents(configuration, population);
    }

    private Module module() throws XMLStreamException {
      String name = text("name");
      String copyOf = null;
      boolean mirrored = false;
      var nodes = new ArrayList<Node>();
      var edges = new ArrayList<Edge>();
      while (!(xml.next() == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals("module"))) {
        if (xml.getEventType() != XMLStreamConstants.START_ELEMENT) {
          continue;
        }
        switch (xml.getLocalName()) {
          case "copy" -> copyOf = text("name");
          case "mirror" -> mirrored = yes("x") || yes("y") || yes("z");
          case "node" -> nodes.add(node());
          case "edge" -> edges.add(new Edge(text("source"), text("destination"), number("weight", 0)));
          default -> {}
        }
      }
      return new Module(name, copyOf, mirrored, nodes, edges);
    }

    private Node node() throws XMLStreamException {
      String type = text("type");
      String label = text("label");
      String transfer = "tanh";
      double bias = 0;
      double[] at = new double[3];
      while (!(xml.next() == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals("node"))) {
        if (xml.getEventType() != XMLStreamConstants.START_ELEMENT) {
          continue;
        }
        switch (xml.getLocalName()) {
          case "transferfunction" -> transfer = text("name");
          case "bias" -> bias = number("value", 0);
          case "position" -> at = new double[] {number("x", 0), number("y", 0), number("z", 0)};
          default -> {}
        }
      }
      return new Node(type, label, transfer, bias, at[0], at[1], at[2]);
    }

    private String text(String attribute) {
      String value = xml.getAttributeValue(null, attribute);
      if (value == null) {
        throw new IllegalArgumentException("<%s> has no \"%s\"".formatted(xml.getLocalName(), attribute));
      }
      return value;
    }

    private boolean yes(String attribute) {
      return "true".equals(xml.getAttributeValue(null, attribute));
    }

    private double number(String attribute, double otherwise) {
      String value = xml.getAttributeValue(null, attribute);
      double number = value == null ? otherwise : Double.parseDouble(value);
      if (!Double.isFinite(number)) {
        throw new IllegalArgumentException("\"%s\" must be a number, not %s".formatted(attribute, value));
      }
      return number;
    }
  }
}
