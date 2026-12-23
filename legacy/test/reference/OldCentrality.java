package reference;

import cholsey.Net;
import isee.cholsey.Genome;
import isee.cholsey.SynapseGene;
import java.util.ArrayList;
import java.util.List;
import util.misc.Graph;
import util.misc.Node;

/** The original centrality measures, normalised to 1 like in the old chart. */
final class OldCentrality {
  private OldCentrality() {}

  static double[] of(Net net, String measure) {
    var graph = new Graph();
    graph.createGraph(net);
    var tool = new brightwell.tools.Centrality();
    try {
      var calculate = tool.getClass().getDeclaredMethod("calculate" + measure + "Centrality", Graph.class);
      calculate.setAccessible(true);
      var nodes = (ArrayList<?>) calculate.invoke(tool, graph);
      var normalise = tool.getClass().getDeclaredMethod("normalise", ArrayList.class);
      normalise.setAccessible(true);
      normalise.invoke(tool, nodes);
      return nodes.stream().mapToDouble(n -> ((Node) n).getValue()).toArray();
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  static boolean onlyOneShortestPath(Genome genome) {
    int n = genome.neurons().size();
    for (int start = 0; start < n; start++) {
      double[] paths = new double[n];
      boolean[] known = new boolean[n];
      known[start] = true;
      var layer = List.of(start);
      while (!layer.isEmpty()) {
        var next = new ArrayList<Integer>();
        for (int v : layer) {
          for (SynapseGene s : genome.synapses()) {
            if (s.source() == v && !known[s.target()]) {
              paths[s.target()]++;
              if (!next.contains(s.target())) {
                next.add(s.target());
              }
            }
          }
        }
        for (int v : next) {
          known[v] = true;
          if (paths[v] > 1) {
            return false;
          }
        }
        layer = List.copyOf(next);
      }
    }
    return true;
  }
}
