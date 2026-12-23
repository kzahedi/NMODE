package nmode.windsor;

import nmode.brightwell.Axis;
import nmode.brightwell.Basins;
import nmode.brightwell.Bifurcation;
import nmode.brightwell.Monitor;
import nmode.brightwell.PeriodMap;
import nmode.brightwell.Reading;
import nmode.brightwell.Sweep;
import nmode.brightwell.Transient;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.windsor.Plan.Span;
import nmode.windsor.Variable.Kind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/**
 * Finds first settings with which a tool shows something for this network. It tries many values quickly and takes
 * those with the most different behaviours. The same network always gets the same ones.
 */
final class Suggest {
  private static final int COLUMNS = 48;
  private static final int WARM_UP = 300;
  private static final int STEPS = 48;
  private static final int LONGEST = 16;
  /** Weights to be added up in all quick tries together, so that it takes at most about a second. */
  private static final double BUDGET = 5e8;

  /** The same for the first calculation. */
  private static final double AFFORDABLE = 5e9;

  /** One value to vary, and what happens then. */
  private record Try(Variable variable, Span range, double score, int neuron) {}

  private Suggest() {}

  static Plan first(Genome genome, Tool tool, Monitor monitor) {
    return affordable(choose(genome, tool, monitor));
  }

  /** Additions and multiplications of the whole calculation, roughly. */
  static double cost(Plan plan) {
    double size = plan.genome().neurons().size();
    double step = size + plan.genome().synapses().size();
    var values = plan.values();
    return switch (plan.tool()) {
      case BIFURCATION -> values.whole("points") * step * (values.whole("warmUp") + values.whole("steps"));
      // Every direction goes through all synapses and is compared with all others.
      case LIAPUNOV ->
          values.whole("points")
              * (step * values.whole("warmUp") + size * (step + 2 * size * size) * values.whole("steps"));
      case BASINS, SETTLING, PERIODS ->
          (double) values.whole("points") * values.whole("points") * step
              * (values.whole("warmUp") + 3.0 * values.whole("longestCycle"));
      case TRANSIENTS, RETURN_MAP, CENTRALITY -> 0;
    };
  }

  /** Fewer points and steps for a large network, so that the first picture does not take minutes. */
  static Plan affordable(Plan plan) {
    double over = cost(plan) / AFFORDABLE;
    if (over <= 1) {
      return plan;
    }
    var values = plan.values();
    boolean map = plan.tool().isMap();
    int points = values.whole("points");
    int fewer = (int) Math.clamp(points / (map ? Math.sqrt(over) : over), map ? 50 : 100, points);
    Plan next = plan.with("points", fewer);
    double still = cost(next) / AFFORDABLE;
    if (still <= 1) {
      return next;
    }
    next = next.with("warmUp", (int) Math.max(200, values.whole("warmUp") / still));
    return map ? next : next.with("steps", (int) Math.max(100, values.whole("steps") / still));
  }

  private static Plan choose(Genome genome, Tool tool, Monitor monitor) {
    Plan plan = Plan.of(genome, tool);
    if (tool == Tool.CENTRALITY) {
      return plan;
    }
    if (Plan.active(genome).length == 0) {
      throw new IllegalArgumentException("This network has only inputs, so nothing happens in it");
    }
    return switch (tool) {
      case TRANSIENTS -> {
        List<Try> inputs = best(plan, List.of(Kind.INPUT), monitor);
        yield inputs.isEmpty() ? plan : plan.withX(inputs.getFirst().variable());
      }
      case RETURN_MAP -> returnMap(plan);
      case BASINS, SETTLING -> basins(plan, monitor);
      case BIFURCATION, LIAPUNOV -> {
        Try best = best(plan, List.of(Kind.INPUT, Kind.BIAS, Kind.WEIGHT), monitor).getFirst();
        yield plan.withNeurons(best.neuron(), best.neuron()).withX(best.variable(), best.range());
      }
      case PERIODS -> periods(plan, monitor);
      case CENTRALITY -> plan;
    };
  }

  /** A range around the present value in which something may happen. */
  static Span range(Genome genome, Variable variable) {
    double now = variable.value(genome);
    double reach = variable.kind() == Kind.WEIGHT ? 0 : reach(genome, variable.index());
    double half =
        switch (variable.kind()) {
          case INPUT -> 1; // Sensors are always from -1 to 1.
          case BIAS -> Math.max(3, reach / 4);
          case WEIGHT -> Math.max(3, Math.abs(now));
          case START -> Math.max(2, reach);
        };
    return round(now - half, now + half);
  }

  /** The largest activation that a neuron can get. */
  private static double reach(Genome genome, int neuron) {
    NeuronGene n = genome.neurons().get(neuron);
    double sum = Math.abs(n.bias());
    for (SynapseGene s : genome.synapses()) {
      sum += s.target() == neuron ? Math.abs(genome.weight(s)) : 0;
    }
    return Math.min(100, sum / Math.max(0.1, 1 - Math.abs(n.kappa())));
  }

  private static Span round(double from, double to) {
    double step = Scale.inside(from, to, 5).step();
    return new Span(clean(step * Math.floor(from / step + 1e-6)), clean(step * Math.ceil(to / step - 1e-6)));
  }

  /** Without the last digits, which come only from calculating, and without -0. */
  private static double clean(double value) {
    return Math.round(value * 1e9) / 1e9 + 0.0;
  }

  /** The best first. */
  private static List<Try> best(Plan plan, List<Kind> kinds, Monitor monitor) {
    Genome genome = plan.genome();
    var candidates = new ArrayList<>(Variable.all(genome, kinds));
    // The largest weights first, because in a large network there is no time for all.
    candidates.sort(
        Comparator.comparingDouble(
            v -> v.kind() == Kind.WEIGHT ? -Math.abs(v.value(genome)) : Double.NEGATIVE_INFINITY));
    double each = (double) COLUMNS * (WARM_UP + STEPS) * (genome.synapses().size() + genome.neurons().size());
    int most = (int) Math.clamp(BUDGET / each, 6, 150);
    List<Variable> some = candidates.subList(0, Math.min(most, candidates.size()));
    return all(some.size(), monitor, i -> attempt(plan, some.get(i)))
        .stream().sorted(Comparator.comparingDouble(t -> -t.score())).toList();
  }

  private static <T> List<T> all(int count, Monitor monitor, IntFunction<T> work) {
    return IntStream.range(0, count).parallel()
        .mapToObj(
            i -> {
              if (monitor.cancelled()) {
                throw new CancellationException();
              }
              return work.apply(i);
            })
        .toList();
  }

  private static Try attempt(Plan plan, Variable variable) {
    Genome genome = plan.genome();
    Span range = range(genome, variable);
    int[] active = Plan.active(genome);
    var readings = IntStream.of(active).mapToObj(Reading::output).toList();
    double[][][] values =
        Bifurcation.calculate(
                plan.setup(), axis(variable, range, COLUMNS), Sweep.RESTART, readings, WARM_UP, STEPS, Monitor.NONE)
            .values();
    int[] periods = IntStream.range(0, COLUMNS).map(c -> period(values, c)).toArray();
    double widest = 0;
    int neuron = plan.neuron();
    for (int r = 0; r < active.length; r++) {
      double low = Double.POSITIVE_INFINITY;
      double high = Double.NEGATIVE_INFINITY;
      for (double[] column : values[r]) {
        for (double v : column) {
          low = Math.min(low, v);
          high = Math.max(high, v);
        }
      }
      // Outputs are what counts outside, so another neuron must show clearly more.
      double wide = (high - low) * (genome.neurons().get(active[r]).type() == NeuronType.OUTPUT ? 2 : 1);
      if (wide > widest) {
        widest = wide;
        neuron = active[r];
      }
    }
    return new Try(variable, range, variety(periods) + Math.min(widest, 4) / 4, neuron);
  }

  /** How many kinds of behaviour, how much is not steady, and how often it changes. */
  private static double variety(int[] periods) {
    var kinds = new HashSet<Integer>();
    int moving = 0;
    int changes = 0;
    for (int i = 0; i < periods.length; i++) {
      kinds.add(periods[i]);
      moving += periods[i] == 1 ? 0 : 1;
      changes += i > 0 && periods[i] != periods[i - 1] ? 1 : 0;
    }
    // Best is a mixture, not a picture that is all noise.
    double share = (double) moving / periods.length;
    return kinds.size() - 1 + 2 * share * (1 - share) + Math.min(changes, 8) / 8.0;
  }

  /** The cycle of all readings together, 0 if there is no short one. */
  private static int period(double[][][] values, int column) {
    for (int p = 1; p <= LONGEST; p++) {
      boolean repeats = true;
      for (int r = 0; r < values.length && repeats; r++) {
        repeats = repeats(values[r][column], p, 0);
      }
      if (repeats) {
        return p;
      }
    }
    return 0;
  }

  static boolean repeats(double[] series, int period, int from) {
    for (int t = from; t + period < series.length; t++) {
      if (!(Math.abs(series[t] - series[t + period]) <= 1e-3)) {
        return false;
      }
    }
    return true;
  }

  private static Axis axis(Variable variable, Span range, int points) {
    return new Axis(variable.parameter(), range.from(), range.to(), points);
  }

  private static Plan periods(Plan plan, Monitor monitor) {
    List<Try> tries = best(plan, List.of(Kind.INPUT, Kind.BIAS, Kind.WEIGHT), monitor);
    Try x = tries.getFirst();
    if (tries.size() == 1) {
      Variable start = Variable.all(plan.genome(), List.of(Kind.START)).getFirst();
      return plan.withX(x.variable(), x.range()).withY(start, range(plan.genome(), start));
    }
    List<Try> others = tries.subList(1, Math.min(9, tries.size()));
    int points = 16;
    List<Double> scores =
        all(
            others.size(),
            monitor,
            i -> {
              int[][] map =
                  PeriodMap.calculate(
                          plan.setup(), axis(x.variable(), x.range(), points),
                          axis(others.get(i).variable(), others.get(i).range(), points), PeriodMap.ALL_NEURONS, WARM_UP,
                          LONGEST, 1e-3, Monitor.NONE)
                      .period();
              return variety(IntStream.range(0, points * points).map(k -> map[k / points][k % points]).toArray());
            });
    int best = IntStream.range(0, scores.size()).boxed().max(Comparator.comparingDouble(scores::get)).orElseThrow();
    Try y = others.get(scores.get(best) == 0 ? 0 : best);
    return plan.withX(x.variable(), x.range()).withY(y.variable(), y.range());
  }

  private static Plan basins(Plan plan, Monitor monitor) {
    Genome genome = plan.genome();
    List<Variable> starts = Variable.all(genome, List.of(Kind.START));
    if (starts.size() == 1) {
      return plan.withX(starts.getFirst(), range(genome, starts.getFirst()));
    }
    // Neurons that others listen to come first; the start of the others is forgotten after one step.
    var ordered = new ArrayList<>(starts);
    ordered.sort(
        Comparator.comparingLong(v -> -genome.synapses().stream().filter(s -> s.source() == v.index()).count()));
    var pairs = new ArrayList<Variable[]>();
    int points = 12;
    double each = (double) points * points * 2 * WARM_UP * (genome.synapses().size() + genome.neurons().size());
    int most = (int) Math.clamp(BUDGET / each, 3, 40);
    for (int b = 1; b < ordered.size() && pairs.size() < most; b++) {
      for (int a = 0; a < b && pairs.size() < most; a++) {
        pairs.add(new Variable[] {ordered.get(a), ordered.get(b)});
      }
    }
    List<Double> scores =
        all(
            pairs.size(),
            monitor,
            i -> {
              Variable a = pairs.get(i)[0];
              Variable b = pairs.get(i)[1];
              var basins =
                  Basins.calculate(
                      plan.setup(), axis(a, range(genome, a), points), axis(b, range(genome, b), points), WARM_UP,
                      LONGEST, 1e-3, Monitor.NONE);
              return mixture(basins);
            });
    int best = IntStream.range(0, scores.size()).boxed().max(Comparator.comparingDouble(scores::get)).orElseThrow();
    // max takes the last of equal ones, but the first pair has the most connections.
    int first = IntStream.range(0, scores.size()).filter(i -> scores.get(i) >= scores.get(best)).findFirst().orElse(best);
    Variable x = pairs.get(first)[0];
    Variable y = pairs.get(first)[1];
    return plan.withX(x, range(genome, x)).withY(y, range(genome, y));
  }

  /** High if several behaviours have similar shares, and a little higher if some starts take longer than others. */
  private static double mixture(Basins basins) {
    double all = basins.x().count() * (double) basins.y().count();
    double mixture = 0;
    for (Basins.Attractor a : basins.attractors()) {
      double share = a.starts() / all;
      mixture -= share * Math.log(share);
    }
    long different = IntStream.range(0, (int) all)
        .map(k -> basins.steps()[k / basins.x().count()][k % basins.x().count()]).distinct().count();
    return mixture + 0.2 * different / all;
  }

  /** If the network comes to rest, one point would be all there is. The way there says more. */
  private static Plan returnMap(Plan plan) {
    int[] active = Plan.active(plan.genome());
    var readings = IntStream.of(active).mapToObj(Reading::output).toList();
    double[][] values = Transient.calculate(plan.setup(), readings, 1300).values();
    int neuron = active[0];
    double widest = -1;
    for (int r = 0; r < active.length; r++) {
      double[] end = Arrays.copyOfRange(values[r], 1000, 1301);
      var range = Arrays.stream(end).summaryStatistics();
      double wide = (range.getMax() - range.getMin())
          * (plan.genome().neurons().get(active[r]).type() == NeuronType.OUTPUT ? 2 : 1);
      if (wide > widest) {
        widest = wide;
        neuron = active[r];
      }
    }
    int last = neuron;
    int index = IntStream.range(0, active.length).filter(i -> active[i] == last).findFirst().orElseThrow();
    boolean rests = IntStream.rangeClosed(1, LONGEST).anyMatch(p -> repeats(values[index], p, 1000));
    Plan chosen = plan.withNeurons(widest < 1e-3 ? plan.neuron() : neuron, widest < 1e-3 ? plan.neuron() : neuron);
    return rests ? chosen.with("warmUp", 0).with("steps", 200) : chosen;
  }
}
