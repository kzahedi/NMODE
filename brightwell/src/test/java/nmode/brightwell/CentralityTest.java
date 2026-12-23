package nmode.brightwell;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class CentralityTest {
  static Genome graph(int size, int... pairs) {
    var synapses = new ArrayList<SynapseGene>();
    for (int i = 0; i < pairs.length; i += 2) {
      synapses.add(SynapseGene.of(pairs[i], pairs[i + 1], 1));
    }
    return Genome.of(Transfer.TANH, Collections.nCopies(size, NeuronGene.of(NeuronType.HIDDEN)), synapses);
  }

  @Test
  void chainAndDiamond() {
    Centrality chain = Centrality.of(graph(4, 0, 1, 1, 2, 2, 3));
    assertArrayEquals(new double[] {0, 1, 1, 0}, chain.betweenness());
    assertArrayEquals(new double[] {1, 1, 1, 0}, chain.out());
    assertArrayEquals(new double[] {0, 1, 1, 1}, chain.in());
    assertArrayEquals(new double[] {0, 1, 1, 0}, chain.degree());
    // Sums of distances: 6, 16 + 3, 32 + 1, 48
    assertArrayEquals(new double[] {1, 6 / 19.0, 6 / 33.0, 6 / 48.0}, chain.closeness(), 1e-15);

    // Two ways from 0 to 3, then on to 4: neuron 3 is on 3 paths (from 0, 1 and 2), neurons 1 and 2 on half of two.
    Centrality diamond = Centrality.of(graph(5, 0, 1, 0, 2, 1, 3, 2, 3, 3, 4));
    assertArrayEquals(new double[] {0, 1 / 3.0, 1 / 3.0, 1, 0}, diamond.betweenness(), 1e-15);
  }

  @Test
  void nothingToDivideBy() {
    Centrality alone = Centrality.of(graph(1, 0, 0));
    assertArrayEquals(new double[] {1}, alone.in());
    assertArrayEquals(new double[] {0}, alone.degree());
    assertArrayEquals(new double[] {0}, alone.closeness());
    assertArrayEquals(new double[] {0}, alone.betweenness());
    assertArrayEquals(new double[] {0.5}, Centrality.average(alone.in(), alone.degree()));
    assertEquals(0, Centrality.of(graph(0)).in().length);
  }

  /** Counts the shortest paths in the simplest possible way. */
  @Test
  void randomNetworksMatchCountingEveryPath() {
    for (int seed = 0; seed < 50; seed++) {
      Genome genome = Examples.random(seed);
      int n = genome.neurons().size();
      double[][] distance = new double[n][n];
      for (double[] row : distance) {
        Arrays.fill(row, Double.POSITIVE_INFINITY);
      }
      for (SynapseGene s : genome.synapses()) {
        distance[s.source()][s.target()] = 1;
      }
      for (int i = 0; i < n; i++) {
        distance[i][i] = 0;
      }
      for (int k = 0; k < n; k++) {
        for (int i = 0; i < n; i++) {
          for (int j = 0; j < n; j++) {
            distance[i][j] = Math.min(distance[i][j], distance[i][k] + distance[k][j]);
          }
        }
      }
      double[] closeness = new double[n];
      double[] betweenness = new double[n];
      for (int s = 0; s < n; s++) {
        double sum = 0;
        for (int t = 0; t < n; t++) {
          sum += Double.isInfinite(distance[s][t]) ? n * n : distance[s][t];
          if (s != t && !Double.isInfinite(distance[s][t])) {
            var paths = new ArrayList<List<Integer>>();
            collect(s, t, List.of(s), distance, paths);
            for (List<Integer> path : paths) {
              for (int v : path.subList(1, path.size() - 1)) {
                betweenness[v] += 1.0 / paths.size();
              }
            }
          }
        }
        closeness[s] = 1 / sum;
      }
      Centrality c = Centrality.of(genome);
      assertArrayEquals(share(closeness), c.closeness(), 1e-12, "seed " + seed);
      assertArrayEquals(share(betweenness), c.betweenness(), 1e-12, "seed " + seed);
    }
  }

  private static void collect(int v, int t, List<Integer> path, double[][] distance, List<List<Integer>> found) {
    if (v == t) {
      found.add(path);
    }
    for (int w = 0; w < distance.length; w++) {
      if (distance[v][w] == 1 && distance[v][t] == 1 + distance[w][t]) {
        var longer = new ArrayList<>(path);
        longer.add(w);
        collect(w, t, longer, distance, found);
      }
    }
  }

  private static double[] share(double[] values) {
    double max = Arrays.stream(values).max().orElseThrow();
    return max == 0 ? values : Arrays.stream(values).map(v -> v / max).toArray();
  }
}
