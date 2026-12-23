package nmode.windsor;

import nmode.brightwell.Axis;
import nmode.brightwell.Basins;
import nmode.brightwell.Bifurcation;
import nmode.brightwell.Centrality;
import nmode.brightwell.Liapunov;
import nmode.brightwell.Monitor;
import nmode.brightwell.PeriodMap;
import nmode.brightwell.Reading;
import nmode.brightwell.ReturnMap;
import nmode.brightwell.Setup;
import nmode.brightwell.Stimulus;
import nmode.brightwell.Sweep;
import nmode.brightwell.Transient;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

/**
 * One calculation with all its settings.
 *
 * @param x what is varied along the horizontal axis, or null if that is not a choice. For {@link Tool#TRANSIENTS} the
 *     input that changes for a while.
 * @param y the same for the vertical axis. Null in a map if there is only one starting value to vary.
 * @param neuron the one that is shown
 * @param other the one on the vertical axis of a return map
 * @param inputs constant value for each input neuron
 * @param values for {@link Tool#parameters}
 * @param viewX the part of the horizontal axis that is shown, if that is not a varied value; null for everything
 * @param viewY the same for the vertical axis
 */
record Plan(
    Genome genome,
    Tool tool,
    Variable x,
    Variable y,
    int neuron,
    int other,
    Sweep sweep,
    List<Double> inputs,
    Values values,
    Span viewX,
    Span viewY) {

  /** Largest difference of two activations that count as equal, as in the original ISEE. */
  static final double TOLERANCE = 1e-4;

  record Span(double from, double to) {
    double size() {
      return to - from;
    }
  }

  Plan {
    inputs = List.copyOf(inputs);
  }

  /** Before there are better values. */
  static Plan of(Genome genome, Tool tool) {
    int[] outputs = genome.indices(NeuronType.OUTPUT);
    int neuron = outputs.length > 0 ? outputs[0] : genome.neurons().size() - 1;
    return new Plan(
        genome, tool, null, null, neuron, neuron, Sweep.RESTART,
        Collections.nCopies(genome.count(NeuronType.INPUT), 0.0), new Values(tool.parameters(), java.util.Map.of()), null,
        null);
  }

  Plan with(Genome changed) {
    return new Plan(changed, tool, x, y, neuron, other, sweep, inputs, values, viewX, viewY);
  }

  Plan with(Values changed) {
    return new Plan(genome, tool, x, y, neuron, other, sweep, inputs, changed, viewX, viewY);
  }

  Plan with(String name, double value) {
    return with(values.with(name, Double.toString(value)));
  }

  Plan with(String name, int value) {
    return with(values.with(name, Integer.toString(value)));
  }

  Plan withX(Variable changed) {
    return new Plan(genome, tool, changed, y, neuron, other, sweep, inputs, values, null, null);
  }

  Plan withY(Variable changed) {
    return new Plan(genome, tool, x, changed, neuron, other, sweep, inputs, values, null, null);
  }

  Plan withNeurons(int newNeuron, int newOther) {
    return new Plan(genome, tool, x, y, newNeuron, newOther, sweep, inputs, values, viewX, null);
  }

  Plan with(Sweep changed) {
    return new Plan(genome, tool, x, y, neuron, other, changed, inputs, values, viewX, viewY);
  }

  Plan withInputs(List<Double> changed) {
    return new Plan(genome, tool, x, y, neuron, other, sweep, changed, values, viewX, viewY);
  }

  Plan withView(Span newX, Span newY) {
    return new Plan(genome, tool, x, y, neuron, other, sweep, inputs, values, newX, newY);
  }

  Plan withX(Variable changed, Span range) {
    return withX(changed).with("fromX", range.from()).with("toX", range.to());
  }

  Plan withY(Variable changed, Span range) {
    return withY(changed).with("fromY", range.from()).with("toY", range.to());
  }

  /** The other tool with everything that both have. */
  Plan as(Tool another) {
    Plan next = of(genome, another);
    var map = next.values.asMap();
    values.asMap().forEach(
        (name, value) -> {
          boolean range = name.startsWith("from") || name.startsWith("to");
          if (map.containsKey(name) && (range || name.equals("start") || another.isMap() && tool.isMap())) {
            map.put(name, value);
          }
        });
    return new Plan(
        genome, another, x, y, neuron, other, another.sweeps() ? sweep : Sweep.RESTART, inputs,
        new Values(next.values.parameters(), map), null, null);
  }

  /** Whether the numbers are the same, although the picture may be another one. */
  boolean sameNumbers(Plan o) {
    boolean same = genome.equals(o.genome) && java.util.Objects.equals(x, o.x) && java.util.Objects.equals(y, o.y)
        && neuron == o.neuron && other == o.other && sweep == o.sweep && inputs.equals(o.inputs)
        && values.equals(o.values);
    boolean basins = (tool == Tool.BASINS || tool == Tool.SETTLING) && (o.tool == Tool.BASINS || o.tool == Tool.SETTLING);
    return same && (tool == o.tool || basins);
  }

  Span rangeX() {
    return new Span(values.number("fromX"), values.number("toX"));
  }

  Span rangeY() {
    return new Span(values.number("fromY"), values.number("toY"));
  }

  Setup setup() {
    Setup setup = Setup.of(genome).withInputs(inputs.stream().mapToDouble(v -> v).toArray());
    int start = values.whole("start");
    return start == 0 ? setup : setup.withRandomStart(start);
  }

  /** All neurons whose output is not simply given. */
  static int[] active(Genome genome) {
    return IntStream.range(0, genome.neurons().size())
        .filter(i -> genome.neurons().get(i).type() != NeuronType.INPUT)
        .toArray();
  }

  private Axis axis(Variable what, String from, String to, int coarse) {
    var axis = new Axis(what.parameter(), values.number(from), values.number(to), values.whole("points"));
    return coarse == 1 ? axis : axis.coarse(coarse);
  }

  /**
   * One of the records of brightwell.
   *
   * @param coarse 1 for all points, more for a rough result in less time
   */
  Object calculate(int coarse, Monitor monitor) {
    return switch (tool) {
      case TRANSIENTS -> transients();
      case BIFURCATION ->
          Bifurcation.calculate(
              setup(), axis(x, "fromX", "toX", coarse), sweep, List.of(Reading.output(neuron)), values.whole("warmUp"),
              values.whole("steps"), monitor);
      case LIAPUNOV ->
          Liapunov.calculate(
              setup(), axis(x, "fromX", "toX", coarse), sweep, values.whole("warmUp"), values.whole("steps"), monitor);
      case BASINS, SETTLING ->
          Basins.calculate(
              setup(), axis(x, "fromX", "toX", coarse), y == null ? null : axis(y, "fromY", "toY", coarse),
              values.whole("warmUp"), values.whole("longestCycle"), TOLERANCE, monitor);
      case PERIODS ->
          PeriodMap.calculate(
              setup(), axis(x, "fromX", "toX", coarse), axis(y, "fromY", "toY", coarse), PeriodMap.ALL_NEURONS,
              values.whole("warmUp"), values.whole("longestCycle"), TOLERANCE, monitor);
      case RETURN_MAP ->
          ReturnMap.calculate(
              setup(), Reading.output(neuron), Reading.output(other), values.whole("delay"), values.whole("warmUp"),
              values.whole("steps"));
      case CENTRALITY -> Centrality.of(genome);
    };
  }

  private Transient transients() {
    var readings = new ArrayList<Reading>();
    for (int i : active(genome)) {
      readings.add(Reading.output(i));
    }
    int steps = values.whole("steps");
    if (x == null) {
      return Transient.calculate(setup(), readings, steps);
    }
    int before = steps / 4;
    int during = steps / 2 - before;
    double rest = inputs.get(inputNumber(x));
    return Transient.calculate(
        setup(), readings,
        Stimulus.pulse(x.parameter(), rest, values.number("pulse"), before, during, steps - before - during));
  }

  private int inputNumber(Variable input) {
    int[] all = genome.indices(NeuronType.INPUT);
    return IntStream.range(0, all.length).filter(i -> all[i] == input.index()).findFirst().orElseThrow();
  }
}
