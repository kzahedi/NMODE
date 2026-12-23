package nmode.brightwell;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import java.io.IOException;
import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * How fast two almost equal states move apart (positive: chaos) or together (negative: steady state or cycle), for
 * each value of a parameter. At 0 the behaviour changes, or the network rotates without ever repeating. There are as
 * many exponents as neurons without the inputs; the largest one decides. In each step the network is replaced by its
 * slope at that point, and the exponents are the average logarithms of the stretching along perpendicular directions
 * (QR method).
 *
 * <p>A learning rule is left running, but its own reaction to a small change is not taken into account.
 *
 * @param exponents for each value of the axis, the largest first. In units of 1/step, natural logarithm.
 */
public record Liapunov(Axis axis, double[][] exponents) {
  /** Directions that vanish completely in one step count as this factor instead of 0, so exponents are above -21. */
  private static final double SMALLEST = 1e-9;

  /**
   * @param warmUp steps before the average begins
   * @param steps over which the average is taken; 1000 give about two digits
   */
  public static Liapunov calculate(
      Setup setup, Axis axis, Sweep sweep, int warmUp, int steps, Monitor monitor) {
    double[][] exponents = new double[axis.count()][];
    sweep.run(
        setup,
        axis,
        monitor,
        (column, network) -> {
          for (int t = 0; t < warmUp; t++) {
            network.step();
          }
          exponents[column] = new Slope(network).exponents(steps);
        });
    return new Liapunov(axis, exponents);
  }

  /** The exponents of the network as it is. */
  public static double[] calculate(Setup setup, int warmUp, int steps) {
    Network network = setup.network(setup.rule());
    for (int t = 0; t < warmUp; t++) {
      network.step();
    }
    return new Slope(network).exponents(steps);
  }

  /** One line for each value of the parameter. */
  public void writeCsv(Appendable out) throws IOException {
    out.append(axis.parameter().name());
    for (int i = 0; i < exponents[0].length; i++) {
      out.append(",exponent ").append(String.valueOf(i + 1));
    }
    out.append('\n');
    for (int c = 0; c < exponents.length; c++) {
      out.append(String.valueOf(axis.value(c)));
      for (double e : exponents[c]) {
        out.append(',').append(String.valueOf(e));
      }
      out.append('\n');
    }
  }

  /** The derivative of one step of a network, applied to a set of perpendicular directions. */
  private static final class Slope {
    private final Network network;
    private final Genome genome;
    private final boolean dynamic;
    // All neurons except the inputs, which nothing can disturb.
    private final int[] neurons;
    private final int size;
    // The synapses between them. Source and target count in "neurons".
    private final int[] source;
    private final int[] target;
    private final int[] gene;
    private final double[] weight;
    private final double[] derivative;
    // directions[k] is one direction.
    private double[][] directions;
    private double[][] next;

    Slope(Network network) {
      this.network = network;
      genome = network.genome();
      dynamic = genome.synapseMode() == SynapseMode.DYNAMIC;
      neurons = IntStream.range(0, network.size()).filter(i -> !isInput(i)).toArray();
      size = neurons.length;
      gene =
          IntStream.range(0, genome.synapses().size())
              .filter(s -> !isInput(genome.synapses().get(s).source()) && !isInput(genome.synapses().get(s).target()))
              .toArray();
      source = new int[gene.length];
      target = new int[gene.length];
      weight = new double[gene.length];
      for (int s = 0; s < gene.length; s++) {
        SynapseGene synapse = genome.synapses().get(gene[s]);
        source[s] = Arrays.binarySearch(neurons, synapse.source());
        target[s] = Arrays.binarySearch(neurons, synapse.target());
        weight[s] = dynamic ? 0 : network.weight(gene[s]);
      }
      derivative = new double[size];
      directions = new double[size][size];
      next = new double[size][size];
      for (int k = 0; k < size; k++) {
        directions[k][k] = 1;
      }
    }

    private boolean isInput(int neuron) {
      return genome.neurons().get(neuron).type() == NeuronType.INPUT;
    }

    double[] exponents(int steps) {
      double[] sum = new double[size];
      for (int t = 0; t < steps; t++) {
        stretch();
        network.step();
        for (int k = 0; k < size; k++) {
          sum[k] += Math.log(Math.max(straighten(k), SMALLEST));
        }
      }
      double[] sorted = new double[size];
      Arrays.sort(sum);
      for (int k = 0; k < size; k++) {
        sorted[k] = sum[size - 1 - k] / steps;
      }
      return sorted;
    }

    /** new activation = kappa * activation + sum(weight * f(activation of source)), so this is its derivative. */
    private void stretch() {
      for (int i = 0; i < size; i++) {
        derivative[i] =
            genome.neurons().get(neurons[i]).type() == NeuronType.READ_BUFFER
                ? 1
                : genome.transfer().derivative(network.activation(neurons[i]));
      }
      if (dynamic) {
        for (int s = 0; s < gene.length; s++) {
          weight[s] =
              network.transmitter(neurons[source[s]])
                  * network.receptor(neurons[target[s]])
                  * genome.synapses().get(gene[s]).type().sign();
        }
      }
      for (int k = 0; k < size; k++) {
        double[] from = directions[k];
        double[] to = next[k];
        for (int i = 0; i < size; i++) {
          to[i] = genome.neurons().get(neurons[i]).kappa() * from[i];
        }
        for (int s = 0; s < gene.length; s++) {
          to[target[s]] += weight[s] * derivative[source[s]] * from[source[s]];
        }
      }
      double[][] swap = directions;
      directions = next;
      next = swap;
    }

    /** Makes direction k perpendicular to those before it and 1 long. Returns how long it was. */
    private double straighten(int k) {
      double[] v = directions[k];
      double before = length(v);
      removeEarlier(k);
      double length = length(v);
      if (length > 1e-14 * before && length > 1e-200) {
        scale(v, 1 / length);
        // Once more, because the rest may be only rounding errors if v was almost parallel to the others.
        removeEarlier(k);
        scale(v, 1 / length(v));
        return length;
      }
      // This direction vanished. Go on with any other one that is perpendicular to the rest.
      for (int i = 0; i < size; i++) {
        Arrays.fill(v, 0);
        v[i] = 1;
        removeEarlier(k);
        double rest = length(v);
        if (rest * rest > 0.5 / size) {
          scale(v, 1 / rest);
          removeEarlier(k);
          scale(v, 1 / length(v));
          break;
        }
      }
      return 0;
    }

    private void removeEarlier(int k) {
      double[] v = directions[k];
      for (int j = 0; j < k; j++) {
        double[] u = directions[j];
        double product = 0;
        for (int i = 0; i < size; i++) {
          product += u[i] * v[i];
        }
        for (int i = 0; i < size; i++) {
          v[i] -= product * u[i];
        }
      }
    }

    private static double length(double[] v) {
      double sum = 0;
      for (double a : v) {
        sum += a * a;
      }
      return Math.sqrt(sum);
    }

    private static void scale(double[] v, double factor) {
      for (int i = 0; i < v.length; i++) {
        v[i] *= factor;
      }
    }
  }
}
