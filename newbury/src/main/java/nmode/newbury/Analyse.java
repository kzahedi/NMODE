package nmode.newbury;

import nmode.brightwell.Axis;
import nmode.brightwell.Basins;
import nmode.brightwell.Bifurcation;
import nmode.brightwell.Centrality;
import nmode.brightwell.Liapunov;
import nmode.brightwell.Monitor;
import nmode.brightwell.Parameter;
import nmode.brightwell.PeriodMap;
import nmode.brightwell.Reading;
import nmode.brightwell.ReturnMap;
import nmode.brightwell.Setup;
import nmode.brightwell.Sweep;
import nmode.brightwell.Transient;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The tools of brightwell. They write tables. */
final class Analyse {
  private static final Pattern AXIS = Pattern.compile("(bias|weight|input|start)(\\d+)=([^:]+):([^:]+)");

  /** Largest difference of two activations that count as equal, as in the original ISEE. */
  private static final double TOLERANCE = 1e-4;

  /** Writes one result. */
  private interface Table {
    void writeCsv(Appendable out) throws IOException;
  }

  private final Arguments arguments;
  private final Genome genome;
  private final int warmUp;

  private Analyse(Arguments arguments, Genome genome) {
    this.arguments = arguments;
    this.genome = genome;
    warmUp = whole("warmup", 1000, 0);
  }

  static void analyse(PrintStream out, List<String> args) throws IOException {
    var arguments =
        new Arguments(
            args,
            List.of(
                "vary", "and", "points", "warmup", "steps", "inputs", "sweep", "neuron", "other", "delay", "maxperiod",
                "seed", "to"));
    String tool = arguments.next("what to calculate, for example bifurcation");
    Path file = Path.of(arguments.next("the network"));
    arguments.end();
    Table result = new Analyse(arguments, Convert.read(file)).calculate(tool);
    String to = arguments.text("to", null);
    if (to == null) {
      result.writeCsv(out);
      return;
    }
    try (var csv = Files.newBufferedWriter(Path.of(to))) {
      result.writeCsv(csv);
    }
    out.println("Wrote " + to);
  }

  private Table calculate(String tool) {
    return switch (tool) {
      case "transient" -> Transient.calculate(setup(), readings(), steps(200))::writeCsv;
      case "bifurcation" ->
          Bifurcation.calculate(setup(), axis("vary", 1000), sweep(), readings(), warmUp, steps(200), Monitor.NONE)::writeCsv;
      case "basins" -> basins();
      case "periods" ->
          PeriodMap.calculate(
                  setup(), axis("vary", 200), axis("and", 200),
                  arguments.text("neuron", null) == null ? PeriodMap.ALL_NEURONS : neuron("neuron", 0), warmUp,
                  maxPeriod(), TOLERANCE, Monitor.NONE)
              ::writeCsv;
      case "returnmap" ->
          ReturnMap.calculate(
                  setup(), Reading.output(neuron("neuron", genome.neurons().size() - 1)),
                  Reading.output(neuron("other", neuron("neuron", genome.neurons().size() - 1))), whole("delay", 1, 0),
                  warmUp, steps(1000))
              ::writeCsv;
      case "liapunov" ->
          Liapunov.calculate(setup(), axis("vary", 1000), sweep(), warmUp, steps(1000), Monitor.NONE)::writeCsv;
      case "centrality" -> Centrality.of(genome)::writeCsv;
      default ->
          throw new UsageException(
              "Unknown calculation "
                  + tool
                  + ". Known: transient, bifurcation, basins, periods, returnmap, liapunov, centrality");
    };
  }

  private Table basins() {
    Axis second = arguments.text("and", null) == null ? null : axis("and", 200);
    return Basins.calculate(setup(), axis("vary", 200), second, warmUp, maxPeriod(), TOLERANCE, Monitor.NONE)::writeCsv;
  }

  private Setup setup() {
    Setup setup = Setup.of(genome);
    String inputs = arguments.text("inputs", null);
    if (inputs != null) {
      String[] words = inputs.split(",");
      var values = new double[words.length];
      for (int i = 0; i < words.length; i++) {
        values[i] = number(words[i], "--inputs");
      }
      setup = setup.withInputs(values);
    }
    return arguments.text("seed", null) == null ? setup : setup.withRandomStart(arguments.whole("seed", 1));
  }

  /** One neuron if --neuron is given, otherwise all except the inputs. */
  private List<Reading> readings() {
    if (arguments.text("neuron", null) != null) {
      return List.of(Reading.output(neuron("neuron", 0)));
    }
    var all = new ArrayList<Reading>();
    for (int i = 0; i < genome.neurons().size(); i++) {
      if (genome.neurons().get(i).type() != NeuronType.INPUT) {
        all.add(Reading.output(i));
      }
    }
    return all;
  }

  private Axis axis(String option, int points) {
    String text = arguments.text(option, null);
    if (text == null) {
      throw new UsageException("Missing: --" + option + " <what>=<from>:<to>, for example bias2=-4:4");
    }
    Matcher m = AXIS.matcher(text);
    if (!m.matches()) {
      throw new UsageException("--%s: use bias<n>, weight<n>, input<n> or start<n>, then =<from>:<to>, not %s"
          .formatted(option, text));
    }
    int index = Integer.parseInt(m.group(2));
    boolean weight = m.group(1).equals("weight");
    check(index, weight ? genome.synapses().size() : genome.neurons().size(), weight ? "synapse" : "neuron");
    Parameter parameter =
        switch (m.group(1)) {
          case "bias" -> new Parameter.Bias(index);
          case "weight" -> new Parameter.Weight(index);
          default -> new Parameter.Activation(index);
        };
    return new Axis(
        parameter, number(m.group(3), "--" + option), number(m.group(4), "--" + option), whole("points", points, 2));
  }

  private Sweep sweep() {
    return switch (arguments.text("sweep", "restart")) {
      case "restart" -> Sweep.RESTART;
      case "random" -> Sweep.RANDOM;
      case "up" -> Sweep.UPWARDS;
      case "down" -> Sweep.DOWNWARDS;
      default -> throw new UsageException("--sweep must be restart, random, up or down");
    };
  }

  private int steps(int standard) {
    return whole("steps", standard, 1);
  }

  private int maxPeriod() {
    return whole("maxperiod", 32, 1);
  }

  private int neuron(String option, int standard) {
    int index = whole(option, standard, 0);
    check(index, genome.neurons().size(), "neuron");
    return index;
  }

  private static void check(int index, int count, String what) {
    if (index >= count) {
      throw new UsageException("There is no %s %d, the last one is %d. See: nmode show".formatted(what, index, count - 1));
    }
  }

  private int whole(String name, int standard, int smallest) {
    long value = arguments.whole(name, standard);
    if (value < smallest || value > 100_000_000) {
      throw new UsageException("--%s must be from %d to 100000000".formatted(name, smallest));
    }
    return (int) value;
  }

  private static double number(String text, String option) {
    try {
      return Double.parseDouble(text);
    } catch (NumberFormatException e) {
      throw new UsageException(option + ": " + text + " is not a number");
    }
  }

  /** Prints the numbers that the other commands use for neurons and synapses. */
  static void show(PrintStream out, List<String> args) throws IOException {
    var arguments = new Arguments(args, List.of());
    Genome genome = Convert.read(Path.of(arguments.next("the network")));
    arguments.end();
    out.printf(
        "%s, %s synapses, learning rule: %s%n", genome.transfer().name().toLowerCase(Locale.ROOT),
        genome.synapseMode().name().toLowerCase(Locale.ROOT),
        genome.learningRule() == null ? "none" : genome.learningRule());
    out.println("neuron  type               bias      decay");
    for (int i = 0; i < genome.neurons().size(); i++) {
      NeuronGene n = genome.neurons().get(i);
      out.printf(
          Locale.ROOT, "%6d  %-12s %10.4f %10.4f%n", i, n.type().name().toLowerCase(Locale.ROOT).replace('_', ' '),
          n.bias(), n.kappa());
    }
    out.println("synapse  from    to   strength");
    for (int i = 0; i < genome.synapses().size(); i++) {
      SynapseGene s = genome.synapses().get(i);
      out.printf(Locale.ROOT, "%7d %5d %5d %10.4f%n", i, s.source(), s.target(), s.strength());
    }
  }
}
