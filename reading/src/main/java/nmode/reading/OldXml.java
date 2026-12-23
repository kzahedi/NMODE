package nmode.reading;

import nmode.cholsey.DaleMode;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.RuleParameters;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseType;
import nmode.cholsey.Transfer;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Spliterator;
import java.util.Spliterators.AbstractSpliterator;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads the XML files of the original ISEE (2002-2008).
 *
 * <p>The old readers sorted the neurons by type before they attached the synapses, and lost some values on the way.
 * Here the neurons keep the order of the file, because the numbers in the synapses refer to it. What the old program
 * did not write is lost: negative kappa, and the levels of a neuron unless both were above 0. For dynamic synapses the
 * file has the weight at the time of writing as strength.
 *
 * <p>Attributes that the old grammar calls optional get the value that the old Hinton used if they are missing.
 */
public final class OldXml {
  private static final Words<Transfer> TRANSFER = new Words<>(Map.of("tanh", Transfer.TANH, "sigm", Transfer.SIGMOID));

  private OldXml() {}

  /**
   * The first network in this file, which may be a single network or an evolution file. The old program saved single
   * networks as an evolution with one individual.
   *
   * @throws FileFormatException if there is no network or it is damaged
   */
  public static Genome readNetwork(Path file) throws IOException {
    try (Reader in = open(file)) {
      return new Parser(in, file + ", ").firstNetwork();
    } catch (UncheckedIOException e) {
      throw e.getCause();
    }
  }

  /** Like {@link #readNetwork(Path)}, with the contents of the file. */
  public static Genome readNetwork(String xml) {
    return new Parser(new StringReader(xml), "").firstNetwork();
  }

  /**
   * All individuals of an evolution file, in the order of the file. They are read one by one while the stream is used,
   * so the file may be larger than the memory. Close the stream, as it keeps the file open.
   *
   * <p>The file of an evolution that was stopped by force has no end. The stream gives all complete individuals and
   * then throws the {@link FileFormatException}.
   */
  public static Stream<Individual> individuals(Path file) throws IOException {
    Reader in = open(file);
    try {
      return individuals(in, file + ", ");
    } catch (UncheckedIOException e) {
      in.close();
      throw e.getCause();
    } catch (RuntimeException e) {
      in.close();
      throw e;
    }
  }

  static Stream<Individual> individuals(Reader in, String file) {
    var parser = new Parser(in, file);
    parser.openEvolution();
    var each =
        new AbstractSpliterator<Individual>(Long.MAX_VALUE, Spliterator.ORDERED | Spliterator.NONNULL) {
          @Override
          public boolean tryAdvance(Consumer<? super Individual> action) {
            Individual next = parser.nextIndividual();
            if (next != null) {
              action.accept(next);
            }
            return next != null;
          }
        };
    return StreamSupport.stream(each, false)
        .onClose(
            () -> {
              try {
                in.close();
              } catch (IOException e) {
                throw new UncheckedIOException(e);
              }
            });
  }

  /**
   * The old program claimed UTF-8 but wrote in the encoding of the machine. This reader replaces what is not UTF-8
   * instead of failing. Only names can contain such letters.
   */
  private static Reader open(Path file) throws IOException {
    return new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8);
  }

  private static final class Parser {
    private final XMLStreamReader xml;
    private final String file;

    private int generation = -1;
    private String population;
    private int populationIndex;

    Parser(Reader in, String file) {
      this.file = file;
      XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
      // The files contain their own grammar, which is not needed. Without it there are no entities at all, so a file
      // cannot make this program open another one.
      factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
      factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
      try {
        xml = factory.createXMLStreamReader(in);
      } catch (XMLStreamException e) {
        throw damaged(e);
      }
    }

    Genome firstNetwork() {
      try {
        while (xml.hasNext()) {
          if (xml.next() == XMLStreamConstants.START_ELEMENT && xml.getLocalName().equals("Net")) {
            return network();
          }
        }
      } catch (XMLStreamException e) {
        throw damaged(e);
      }
      throw new FileFormatException(file + "there is no network in it");
    }

    void openEvolution() {
      try {
        while (xml.next() != XMLStreamConstants.START_ELEMENT) {
          // Grammar and comments.
        }
      } catch (XMLStreamException e) {
        throw damaged(e);
      }
      if (!xml.getLocalName().equals("Evolution")) {
        throw wrong("not an evolution file, it starts with <" + xml.getLocalName() + ">");
      }
    }

    /** Null at the end of the file. */
    Individual nextIndividual() {
      try {
        while (xml.hasNext()) {
          if (xml.next() != XMLStreamConstants.START_ELEMENT) {
            continue;
          }
          switch (xml.getLocalName()) {
            case "Generation" -> {
              generation = integer("Index");
              population = null;
            }
            case "Population" -> {
              population = required("Name");
              populationIndex = integer("Index");
            }
            case "EvoObject" -> {
              return individual();
            }
            case "Comment" -> {}
            default -> throw unexpected();
          }
        }
        return null;
      } catch (XMLStreamException e) {
        throw damaged(e);
      }
    }

    private Individual individual() throws XMLStreamException {
      if (generation < 0 || population == null) {
        throw wrong("<EvoObject> outside of a generation and population");
      }
      int index = integer("Index");
      double outputPerformance = performance("OutPerf");
      double systemPerformance = performance("SysPerf");
      int age = integer("Age");
      int pin = optional("PIN") == null ? -1 : integer("PIN");
      int parentPin = optional("ParentsPIN") == null ? -1 : integer("ParentsPIN");
      Genome genome = null;
      while (nextChild()) {
        expect("Net");
        if (genome != null) {
          throw wrong("a second network in the same individual");
        }
        genome = network();
      }
      if (genome == null) {
        throw wrong("an individual without a network");
      }
      return new Individual(
          generation, population, populationIndex, index, outputPerformance, systemPerformance, age, pin, parentPin,
          genome);
    }

    private Genome network() throws XMLStreamException {
      Transfer transfer = word("Transferfunction", TRANSFER);
      var synapseMode = word("SynapseMode", Words.SYNAPSE_MODE);
      String rule = optional("LearningRule");
      List<Double> properties = properties();
      var neurons = new ArrayList<NeuronGene>();
      var synapses = new ArrayList<SynapseGene>();
      while (nextChild()) {
        expect("Neuron");
        int target = neurons.size();
        neurons.add(neuron());
        while (nextChild()) {
          expect("Synapse");
          synapses.add(synapse(target));
          if (nextChild()) {
            throw unexpected();
          }
        }
      }
      try {
        return new Genome(transfer, synapseMode, rule, properties, neurons, synapses);
      } catch (IllegalArgumentException e) {
        throw wrong(e.getMessage());
      }
    }

    private NeuronGene neuron() {
      return new NeuronGene(
          word("Layer", Words.NEURON_TYPE),
          number("Bias"),
          number("Kappa", 0),
          number("TransmitterLevel", 0),
          number("ReceptorLevel", 0),
          new RuleParameters(
              number("Alpha", 0),
              number("Beta", 0),
              number("Gamma", 0),
              number("Delta", 0),
              number("My", 0.015),
              number("Ny", 0.015)),
          word("Process", Words.PROCESS),
          optional("DaleMode") == null ? DaleMode.UNDEFINED : word("DaleMode", Words.DALE));
    }

    private SynapseGene synapse(int target) {
      return new SynapseGene(
          integer("Source"),
          target,
          number("Strength"),
          optional("SynapseType") == null ? SynapseType.INHIBITORY : word("SynapseType", Words.SYNAPSE_TYPE),
          word("Process", Words.PROCESS));
    }

    private List<Double> properties() {
      var values = new ArrayList<Double>();
      String text = optional("Properties");
      if (text != null && !text.isBlank()) {
        for (String value : text.split(",", -1)) {
          values.add(finite("Properties", value));
        }
      }
      return values;
    }

    /** Moves to the next element inside the present one. False if there is none, then the present one is finished. */
    private boolean nextChild() throws XMLStreamException {
      while (true) {
        int event = xml.next();
        if (event == XMLStreamConstants.START_ELEMENT) {
          return true;
        }
        if (event == XMLStreamConstants.END_ELEMENT) {
          return false;
        }
      }
    }

    private void expect(String name) {
      if (!xml.getLocalName().equals(name)) {
        throw unexpected();
      }
    }

    private String optional(String name) {
      return xml.getAttributeValue(null, name);
    }

    private String required(String name) {
      String value = optional(name);
      if (value == null) {
        throw wrong("<%s> has no %s".formatted(xml.getLocalName(), name));
      }
      return value;
    }

    private <E> E word(String name, Words<E> words) {
      try {
        return words.meaning(required(name).strip());
      } catch (IllegalArgumentException e) {
        throw wrong(name + ": " + e.getMessage());
      }
    }

    private int integer(String name) {
      String value = required(name);
      try {
        return Integer.parseInt(value.strip());
      } catch (NumberFormatException e) {
        throw wrong("%s: \"%s\" is not a whole number".formatted(name, value));
      }
    }

    private double number(String name, double missing) {
      return optional(name) == null ? missing : number(name);
    }

    private double number(String name) {
      return finite(name, required(name));
    }

    private double finite(String name, String text) {
      double value = parse(name, text);
      if (!Double.isFinite(value)) {
        throw wrong("%s: must be a number, not %s".formatted(name, text));
      }
      return value;
    }

    /** NaN is possible here, because a simulator could return it. */
    private double performance(String name) {
      return parse(name, required(name));
    }

    private double parse(String name, String text) {
      try {
        return Double.parseDouble(text);
      } catch (NumberFormatException e) {
        throw wrong("%s: \"%s\" is not a number".formatted(name, text));
      }
    }

    private FileFormatException unexpected() {
      return wrong("unexpected <" + xml.getLocalName() + ">");
    }

    /** The parser knows only where an element's start tag ends, and the old program wrote long ones over many lines. */
    private FileFormatException wrong(String message) {
      return new FileFormatException("%sline %d: %s".formatted(file, xml.getLocation().getLineNumber(), message));
    }

    private RuntimeException damaged(XMLStreamException e) {
      if (e.getNestedException() instanceof IOException io) {
        return new UncheckedIOException(io);
      }
      // The parser repeats the position in front of its message.
      String message = String.valueOf(e.getMessage()).replaceFirst("(?s).*\nMessage: ", "");
      String where = e.getLocation() == null ? "" : "line " + e.getLocation().getLineNumber() + ": ";
      return new FileFormatException(file + where + message, e);
    }
  }
}
