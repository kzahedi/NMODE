package nmode.windsor;

import nmode.donnington.Parameter;
import nmode.windsor.Variable.Kind;
import java.util.ArrayList;
import java.util.List;

/** The calculations of Analyse, in the order in which one usually needs them. */
enum Tool {
  TRANSIENTS("Transients", "What each neuron does step by step, and how it answers when an input changes for a while."),
  BIFURCATION(
      "Bifurcation",
      "Which outputs occur in the long run while one value changes. A line is a steady state, several lines are a "
          + "cycle, a cloud is chaos."),
  BASINS("Basins", "Which behaviour each starting point leads to in the long run."),
  SETTLING("Steps to settle", "How many steps each starting point takes until the network stays on its behaviour."),
  PERIODS("Period map", "How long the cycle is that the network ends up in, for each pair of values."),
  RETURN_MAP("Return map", "Each output against a later one. A few points are a cycle, a curve with folds is chaos."),
  LIAPUNOV(
      "Liapunov exponents",
      "Whether two almost equal states move together (below 0) or apart (above 0, chaos), while one value changes."),
  CENTRALITY("Centrality", "How important each neuron is for the flow of signals. Only the connections count, not the weights.");

  private static final List<Kind> ANY = List.of(Kind.BIAS, Kind.WEIGHT, Kind.INPUT, Kind.START);
  private static final double LIMIT = 1e6;

  final String label;
  final String help;

  Tool(String label, String help) {
    this.label = label;
    this.help = help;
  }

  /** What can be on the horizontal axis. Empty if that is not a choice. */
  List<Kind> kindsX() {
    return switch (this) {
      case BIFURCATION, PERIODS, LIAPUNOV -> ANY;
      case BASINS, SETTLING -> List.of(Kind.START);
      case TRANSIENTS, RETURN_MAP, CENTRALITY -> List.of();
    };
  }

  /** The same for the vertical axis. */
  List<Kind> kindsY() {
    return isMap() ? kindsX() : List.of();
  }

  /** Whether each point of the picture is a calculation of its own. */
  boolean isMap() {
    return this == BASINS || this == SETTLING || this == PERIODS;
  }

  boolean sweeps() {
    return this == BIFURCATION || this == LIAPUNOV;
  }

  /** Whether it shows one neuron, which can be chosen. */
  boolean hasNeuron() {
    return this == BIFURCATION || this == RETURN_MAP;
  }

  boolean hasInputs() {
    return this != CENTRALITY;
  }

  /** The numbers it needs. The ranges come first. */
  List<Parameter> parameters() {
    var all = new ArrayList<Parameter>();
    if (!kindsX().isEmpty()) {
      all.add(Parameter.number("fromX", "Where the horizontal axis begins", -LIMIT, LIMIT, -1));
      all.add(Parameter.number("toX", "Where the horizontal axis ends", -LIMIT, LIMIT, 1));
    }
    if (isMap()) {
      all.add(Parameter.number("fromY", "Where the vertical axis begins", -LIMIT, LIMIT, -1));
      all.add(Parameter.number("toY", "Where the vertical axis ends", -LIMIT, LIMIT, 1));
      all.add(Parameter.whole("points", "Along each axis", 2, 600, 200));
    } else if (sweeps()) {
      all.add(Parameter.whole("points", "Values along the axis", 2, 4000, 1000));
    }
    if (this == TRANSIENTS) {
      all.add(Parameter.whole("steps", "How long the network runs", 2, 20_000, 200));
      all.add(Parameter.number("pulse", "The input has this value from a quarter to half of the time", -LIMIT, LIMIT, 1));
    } else if (this != CENTRALITY) {
      all.add(Parameter.whole("warmUp", "Steps before anything counts, so that the network can settle", 0, 100_000, 1000));
    }
    switch (this) {
      case BIFURCATION -> all.add(Parameter.whole("steps", "Outputs shown for each value", 1, 2000, 200));
      case LIAPUNOV -> all.add(Parameter.whole("steps", "Steps for the average. More give more exact values", 10, 100_000, 1000));
      case RETURN_MAP -> {
        all.add(Parameter.whole("steps", "Points in the picture", 1, 200_000, 3000));
        all.add(Parameter.whole("delay", "Steps between the two outputs. 0 with two neurons shows the attractor", 0, 1000, 1));
      }
      case BASINS, SETTLING, PERIODS ->
          all.add(Parameter.whole("longestCycle", "Longer cycles count as none", 1, 1000, 32));
      default -> {}
    }
    if (hasInputs()) {
      all.add(
          Parameter.whole(
              "start", "Each number is another random start of all neurons. 0: all begin with 0", 0, Integer.MAX_VALUE, 1));
    }
    return all;
  }
}
