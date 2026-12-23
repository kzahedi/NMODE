package nmode.windsor;

import nmode.brightwell.Axis;
import nmode.brightwell.Basins;
import nmode.brightwell.Bifurcation;
import nmode.brightwell.Centrality;
import nmode.brightwell.Liapunov;
import nmode.brightwell.PeriodMap;
import nmode.brightwell.ReturnMap;
import nmode.brightwell.Transient;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/** Puts the result of a calculation into words. */
final class Findings {
  /** The colours for periods. Cycles that come from each other by doubling share a hue. */
  enum Look {
    STEADY,
    TWO,
    FOUR,
    EIGHT,
    THREE,
    SIX,
    FIVE,
    OTHER,
    NONE
  }

  /** The colours for attractors. */
  static final int GROUPS = 4;

  /** What the point under the mouse means. {@code values} are those of the varied parameters there. */
  record Point(List<String> lines, Map<Variable, Double> values) {
    /** The network with these values, or null if they are not part of a network. */
    Genome in(Genome genome) {
      Genome changed = genome;
      for (var each : values.entrySet()) {
        if (!each.getKey().kind().inNetwork()) {
          return null;
        }
        changed = each.getKey().in(changed, each.getValue());
      }
      return values.isEmpty() ? null : changed;
    }
  }

  private static final int LONGEST = 32;
  private static final String CHAOS = "No short cycle: chaos, a long cycle, or not settled yet";

  private final Plan plan;
  private final Object data;
  private final String[] names;

  /** @param names of the neurons */
  Findings(Outcome outcome, String[] names) {
    plan = outcome.plan();
    data = outcome.data();
    this.names = names;
  }

  static Look look(int period) {
    return switch (period) {
      case 0 -> Look.NONE;
      case 1 -> Look.STEADY;
      case 2 -> Look.TWO;
      case 3 -> Look.THREE;
      case 4 -> Look.FOUR;
      case 5, 10, 20 -> Look.FIVE;
      case 6, 12, 24 -> Look.SIX;
      case 8, 16, 32 -> Look.EIGHT;
      default -> Look.OTHER;
    };
  }

  /** Whether a signal can come back to where it was. Without that, every network comes to rest. */
  static boolean hasLoops(Genome genome) {
    int size = genome.neurons().size();
    if (genome.neurons().stream().anyMatch(n -> Math.abs(n.kappa()) >= 1)) {
      return true;
    }
    int[] waiting = new int[size];
    genome.synapses().forEach(s -> waiting[s.target()]++);
    var free = new java.util.ArrayDeque<Integer>();
    IntStream.range(0, size).filter(i -> waiting[i] == 0).forEach(free::add);
    int done = 0;
    while (!free.isEmpty()) {
      int next = free.remove();
      done++;
      for (SynapseGene s : genome.synapses()) {
        if (s.source() == next && --waiting[s.target()] == 0) {
          free.add(s.target());
        }
      }
    }
    return done < size;
  }

  /** The most important result, in one or two sentences. */
  String summary() {
    String text =
        switch (data) {
          case Transient t -> ending(t);
          case Bifurcation b -> shares(b.axis().count(), c -> new int[] {period(b.values()[0][c], 0)}, "of the values");
          case Basins b -> plan.tool() == Tool.BASINS ? basins(b) : settling(b);
          case PeriodMap p -> shares(p.y().count(), r -> p.period()[r], "of the pairs");
          case ReturnMap r -> returnMap(r);
          case Liapunov l -> liapunov(l);
          case Centrality c -> "";
          default -> throw new IllegalStateException();
        };
    boolean fixed = !(data instanceof Centrality) && !(data instanceof Transient) && !hasLoops(plan.genome());
    return fixed ? text + " This network has no loops, so it always comes to rest." : text;
  }

  private static int period(double[] series, int from) {
    for (int p = 1; p <= LONGEST && 2 * p <= series.length - from; p++) {
      if (Suggest.repeats(series, p, from)) {
        return p;
      }
    }
    return 0;
  }

  static String behaviour(int period) {
    return period == 0 ? CHAOS : period == 1 ? "Steady state" : "Cycle of " + period + " steps";
  }

  private static String ending(Transient t) {
    int from = t.values()[0].length * 3 / 4;
    for (int p = 1; p <= LONGEST && 2 * p <= t.values()[0].length - from; p++) {
      int period = p;
      if (Arrays.stream(t.values()).allMatch(series -> Suggest.repeats(series, period, from))) {
        return p == 1 ? "At the end it is at rest." : "At the end it repeats every " + p + " steps.";
      }
    }
    return "At the end it does not repeat: chaos, a long cycle, or it has not settled yet.";
  }

  private static String shares(int count, IntFunction<int[]> periods, String ofWhat) {
    int all = 0;
    int steady = 0;
    int none = 0;
    for (int i = 0; i < count; i++) {
      for (int p : periods.apply(i)) {
        all++;
        steady += p == 1 ? 1 : 0;
        none += p == 0 ? 1 : 0;
      }
    }
    if (steady == all) {
      return "A steady state everywhere.";
    }
    var parts = new ArrayList<String>();
    if (steady > 0) {
      parts.add("a steady state for " + percent(steady, all) + " " + ofWhat);
    }
    if (all - steady - none > 0) {
      parts.add("a cycle for " + percent(all - steady - none, all));
    }
    if (none > 0) {
      parts.add("no short cycle for " + percent(none, all));
    }
    if (steady == 0) {
      parts.set(0, parts.getFirst() + " " + ofWhat);
    }
    String text = String.join(", ", parts) + ".";
    return Character.toUpperCase(text.charAt(0)) + text.substring(1);
  }

  static String percent(double part, double all) {
    double p = 100 * part / all;
    return p > 0 && p < 1 ? "less than 1%" : p < 100 && p > 99 ? "more than 99%" : Math.round(p) + "%";
  }

  private static String basins(Basins b) {
    int count = b.attractors().size();
    boolean lost = Arrays.stream(b.attractor()).flatMapToInt(Arrays::stream).anyMatch(a -> a == Basins.NONE);
    if (count == 0) {
      return "The activations grow without limit from every start.";
    }
    String some = lost && count < Basins.MAX_ATTRACTORS ? " From some starts the activations grow without limit." : "";
    long open = b.attractors().stream().filter(a -> a.period() == 0).count();
    return count == 1
        ? "All starting points lead to the same behaviour." + some
        : count + " different behaviours. "
            + (open < 2
                ? "The network remembers where it started."
                : open + " of them have no short cycle and only different averages, so they may be the same.")
            + some;
  }

  private static String settling(Basins b) {
    int[] all = Arrays.stream(b.steps()).flatMapToInt(Arrays::stream).toArray();
    int[] settled = IntStream.of(all).filter(s -> s != Basins.NONE).sorted().toArray();
    if (settled.length == 0) {
      return "No starting point settles on a short cycle.";
    }
    int never = all.length - settled.length;
    return "Half of the starting points settle within " + Words.count(settled[settled.length / 2], "step")
        + ", the slowest needs " + settled[settled.length - 1] + "."
        + (never == 0 ? "" : " " + percent(never, all.length) + " do not settle on a short cycle.");
  }

  private String returnMap(ReturnMap r) {
    int from = r.x().length * 3 / 4;
    int period = period(r.x(), from);
    String way = plan.values().whole("warmUp") == 0 ? " The dots also show the way there." : "";
    return switch (period) {
      case 0 -> "It does not repeat within " + LONGEST + " steps.";
      case 1 -> "It comes to rest at one point." + way;
      default -> "It ends in a cycle of " + period + " steps." + way;
    };
  }

  private String liapunov(Liapunov l) {
    int chaotic = 0;
    int highest = 0;
    for (int c = 0; c < l.exponents().length; c++) {
      chaotic += l.exponents()[c][0] > 0.005 ? 1 : 0;
      highest = l.exponents()[c][0] > l.exponents()[highest][0] ? c : highest;
    }
    String most = "The largest exponent is " + Words.number(l.exponents()[highest][0], 3) + ", at "
        + Words.number(l.axis().value(highest), 2) + ".";
    return chaotic == 0
        ? "No chaos in this range. " + most
        : "Chaos for " + percent(chaotic, l.exponents().length) + " of the values. " + most;
  }

  /** The lengths of the cycles that occur in a period map, by colour. */
  Map<Look, String> periods() {
    var found = new TreeMap<Look, TreeSet<Integer>>();
    for (int[] row : ((PeriodMap) data).period()) {
      for (int p : row) {
        found.computeIfAbsent(look(p), l -> new TreeSet<>()).add(p);
      }
    }
    var words = new LinkedHashMap<Look, String>();
    found.forEach(
        (look, lengths) ->
            words.put(
                look,
                switch (look) {
                  case STEADY -> "Steady state";
                  case NONE -> "None: chaos or longer";
                  case OTHER -> "Other lengths";
                  default ->
                      "Period " + String.join(", ", lengths.stream().map(String::valueOf).toList());
                }));
    return words;
  }

  /** One line for each colour of the basins, the largest first. */
  List<String> attractors() {
    var b = (Basins) data;
    double all = b.x().count() * (double) b.attractor().length;
    var lines = new ArrayList<String>();
    double rest = 0;
    for (int i = 0; i < b.attractors().size(); i++) {
      Basins.Attractor a = b.attractors().get(i);
      if (i < GROUPS) {
        lines.add(attractor(a) + ", " + percent(a.starts(), all));
      } else {
        rest += a.starts();
      }
    }
    if (rest > 0) {
      int others = b.attractors().size() - GROUPS;
      lines.add(others + (others == 1 ? " other, " : " others, ") + percent(rest, all));
    }
    return lines;
  }

  /** What it means that a start belongs to no attractor. */
  static String none(Basins b) {
    return b.attractors().size() < Basins.MAX_ATTRACTORS ? "Grows without limit" : "One of even more behaviours";
  }

  private String attractor(Basins.Attractor a) {
    if (a.period() == 0) {
      return "No short cycle";
    }
    if (a.period() > 1) {
      return "Cycle of " + a.period();
    }
    int[] outputs = plan.genome().indices(NeuronType.OUTPUT);
    int shown = outputs.length > 0 ? outputs[0] : Plan.active(plan.genome())[0];
    return "Steady, " + names[shown] + " " + Words.number(output(shown, a.states()[0][shown]), 2);
  }

  private double output(int neuron, double activation) {
    return plan.genome().neurons().get(neuron).type() == NeuronType.READ_BUFFER
        ? activation
        : plan.genome().transfer().apply(activation);
  }

  private String value(Variable variable, double value, Plan.Span range) {
    return variable.name(plan.genome(), names) + ": " + Words.number(value, digits(range));
  }

  /** As many digits as make a difference in this range. */
  static int digits(Plan.Span range) {
    return range == null ? 2 : (int) Math.clamp(2 - Math.floor(Math.log10(Math.max(1e-9, range.size() / 2))), 1, 9);
  }

  private static int index(Axis axis, double value) {
    double share = (value - axis.from()) / (axis.to() - axis.from());
    return Math.clamp(Math.round(share * (axis.count() - 1)), 0, axis.count() - 1);
  }

  /** What is at this place of the picture, in the units of its axes. */
  Point at(double x, double y) {
    var lines = new ArrayList<String>();
    var values = new LinkedHashMap<Variable, Double>();
    switch (data) {
      case Transient t -> {
        int step = Math.clamp(Math.round(x), 0, t.values()[0].length - 1);
        lines.add("Step " + step);
        int[] active = Plan.active(plan.genome());
        for (int r = 0; r < Math.min(active.length, 12); r++) {
          lines.add(names[active[r]] + ": " + Words.number(t.values()[r][step], 3));
        }
      }
      case Bifurcation b -> {
        int c = index(b.axis(), x);
        values.put(plan.x(), b.axis().value(c));
        lines.add(value(plan.x(), b.axis().value(c), plan.rangeX()));
        double[] series = b.values()[0][c];
        int period = period(series, 0);
        lines.add(behaviour(period));
        if (period == 1) {
          lines.add(names[plan.neuron()] + ": " + Words.number(series[0], 3));
        } else {
          var range = Arrays.stream(series).summaryStatistics();
          lines.add(names[plan.neuron()] + " from " + Words.number(range.getMin(), 3) + " to "
              + Words.number(range.getMax(), 3));
        }
      }
      case Liapunov l -> {
        int c = index(l.axis(), x);
        values.put(plan.x(), l.axis().value(c));
        lines.add(value(plan.x(), l.axis().value(c), plan.rangeX()));
        double largest = l.exponents()[c][0];
        lines.add("Largest exponent " + Words.number(largest, 4));
        lines.add(largest > 0.005 ? "Chaos" : largest > -0.005 ? "On the border: slow, or it never quite repeats" : "Steady state or cycle");
      }
      case PeriodMap p -> {
        int c = index(p.x(), x);
        int r = index(p.y(), y);
        values.put(plan.x(), p.x().value(c));
        values.put(plan.y(), p.y().value(r));
        lines.add(value(plan.x(), p.x().value(c), plan.rangeX()));
        lines.add(value(plan.y(), p.y().value(r), plan.rangeY()));
        lines.add(behaviour(p.period()[r][c]));
      }
      case Basins b -> {
        int c = index(b.x(), x);
        int r = b.y() == null ? 0 : index(b.y(), y);
        values.put(plan.x(), b.x().value(c));
        lines.add(value(plan.x(), b.x().value(c), plan.rangeX()));
        if (b.y() != null) {
          values.put(plan.y(), b.y().value(r));
          lines.add(value(plan.y(), b.y().value(r), plan.rangeY()));
        }
        int a = b.attractor()[r][c];
        int steps = b.steps()[r][c];
        lines.add(a == Basins.NONE ? none(b) : attractor(b.attractors().get(a)));
        lines.add(steps == Basins.NONE ? "Does not settle" : "Settles after " + Words.count(steps, "step"));
      }
      case ReturnMap r -> {
        lines.add(names[plan.neuron()] + ": " + Words.number(x, 3));
        int delay = plan.values().whole("delay");
        lines.add(names[plan.other()] + (delay == 0 ? "" : " " + Words.count(delay, "step") + " later") + ": "
            + Words.number(y, 3));
      }
      default -> {}
    }
    return new Point(lines, values);
  }
}
