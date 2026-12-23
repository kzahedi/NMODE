package nmode.brightwell;

import nmode.cholsey.Genome;
import nmode.cholsey.SynapseGene;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * How important each neuron is for the flow of signals, judged only by which neurons are connected: weights play no
 * role. In every measure the most important neuron has the value 1 and the others their share of it.
 *
 * @param in number of synapses into the neuron
 * @param out number of synapses from the neuron
 * @param degree number of ways from one synapse into the neuron to one that leaves it, without synapses from the neuron
 *     to itself. 0 for neurons that only receive or only send.
 * @param closeness high if signals from this neuron reach all others in few steps: 1 / sum of the shortest distances. A
 *     neuron that cannot be reached counts as far away, with the distance (number of neurons)<sup>2</sup>.
 * @param betweenness how many of the shortest paths between two other neurons pass this one. If there are several
 *     shortest paths between two neurons, each counts as a fraction.
 */
public record Centrality(double[] in, double[] out, double[] degree, double[] closeness, double[] betweenness) {

  public static Centrality of(Genome genome) {
    int size = genome.neurons().size();
    double[] in = new double[size];
    double[] out = new double[size];
    double[] inOthers = new double[size];
    double[] outOthers = new double[size];
    boolean[][] connected = new boolean[size][size];
    for (SynapseGene s : genome.synapses()) {
      out[s.source()]++;
      in[s.target()]++;
      if (s.source() != s.target()) {
        outOthers[s.source()]++;
        inOthers[s.target()]++;
        connected[s.source()][s.target()] = true;
      }
    }
    double[] degree = new double[size];
    double[] closeness = new double[size];
    double[] betweenness = new double[size];
    for (int i = 0; i < size; i++) {
      degree[i] = inOthers[i] * outOthers[i];
      follow(i, connected, closeness, betweenness);
    }
    return new Centrality(share(in), share(out), share(degree), share(closeness), share(betweenness));
  }

  /** All shortest paths from one neuron (U. Brandes, A faster algorithm for betweenness centrality, 2001). */
  private static void follow(int start, boolean[][] connected, double[] closeness, double[] betweenness) {
    int size = connected.length;
    int[] distance = new int[size];
    double[] paths = new double[size];
    int[] order = new int[size];
    int reached = 0;
    Arrays.fill(distance, -1);
    distance[start] = 0;
    paths[start] = 1;
    var queue = new ArrayDeque<Integer>();
    queue.add(start);
    while (!queue.isEmpty()) {
      int v = queue.remove();
      order[reached++] = v;
      for (int w = 0; w < size; w++) {
        if (connected[v][w]) {
          if (distance[w] < 0) {
            distance[w] = distance[v] + 1;
            queue.add(w);
          }
          if (distance[w] == distance[v] + 1) {
            paths[w] += paths[v];
          }
        }
      }
    }
    double sum = 0;
    for (int d : distance) {
      sum += d < 0 ? (double) size * size : d;
    }
    closeness[start] = sum == 0 ? 0 : 1 / sum;

    double[] passing = new double[size];
    for (int i = reached - 1; i > 0; i--) {
      int w = order[i];
      for (int v = 0; v < size; v++) {
        if (connected[v][w] && distance[v] >= 0 && distance[v] + 1 == distance[w]) {
          passing[v] += paths[v] / paths[w] * (1 + passing[w]);
        }
      }
      betweenness[w] += passing[w];
    }
  }

  private static double[] share(double[] values) {
    double max = Arrays.stream(values).max().orElse(0);
    return max == 0 ? values : Arrays.stream(values).map(v -> v / max).toArray();
  }

  /** The average of some of the measures, for example {@code average(c.in(), c.closeness())}. */
  public static double[] average(double[]... measures) {
    double[] average = new double[measures[0].length];
    for (int i = 0; i < average.length; i++) {
      for (double[] m : measures) {
        average[i] += m[i];
      }
      average[i] /= measures.length;
    }
    return average;
  }

  /** One line per neuron. */
  public void writeCsv(Appendable out) throws IOException {
    Csv.row(out, "neuron", "in", "out", "degree", "closeness", "betweenness");
    for (int i = 0; i < in.length; i++) {
      Csv.row(out, i, in[i], this.out[i], degree[i], closeness[i], betweenness[i]);
    }
  }
}
