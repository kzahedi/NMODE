package nmode.brightwell;

import nmode.cholsey.Network;
import java.util.function.ToDoubleFunction;

/**
 * A number that is read from the running network after a step.
 *
 * @param name for the axis of a plot and the header of a CSV file
 */
public record Reading(String name, ToDoubleFunction<Network> value) {

  public static Reading output(int neuron) {
    return new Reading("output " + neuron, n -> n.output(neuron));
  }

  public static Reading activation(int neuron) {
    return new Reading("activation " + neuron, n -> n.activation(neuron));
  }

  public static Reading bias(int neuron) {
    return new Reading("bias " + neuron, n -> n.bias(neuron));
  }

  public static Reading transmitter(int neuron) {
    return new Reading("transmitter " + neuron, n -> n.transmitter(neuron));
  }

  public static Reading receptor(int neuron) {
    return new Reading("receptor " + neuron, n -> n.receptor(neuron));
  }

  public static Reading weight(int synapse) {
    return new Reading("weight " + synapse, n -> n.weight(synapse));
  }

  /** The average output of all neurons, inputs included. One number for the state of the whole network. */
  public static Reading meanOutput() {
    return new Reading(
        "mean output",
        n -> {
          double sum = 0;
          for (int i = 0; i < n.size(); i++) {
            sum += n.output(i);
          }
          return sum / n.size();
        });
  }

  double of(Network network) {
    return value.applyAsDouble(network);
  }
}
