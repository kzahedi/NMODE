package nmode.donnington;

import nmode.cholsey.Network;
import nmode.cholsey.NeuronType;
import nmode.cholsey.Transfer;
import java.util.List;
import java.util.SplittableRandom;

/**
 * One network in one simulator, from the start to the end of the task. Maps sensors to -1..1 and the outputs of the
 * network, -1..1 for tanh and 0..1 for the sigmoid, to the motors.
 */
public final class Trial {
  private final Network network;
  private final Environment environment;
  private final Spec spec;
  private final boolean sigmoid;
  private final double[] inputs;
  private final double[] outputs;
  private final double[] motors;

  private double[] sensors;
  private double fitness;
  private int steps;
  private boolean finished;

  /** Resets both. The seed decides on the start of the simulator. */
  public Trial(Network network, Environment environment, long seed) {
    this(network, environment, seed, false);
  }

  /**
   * Resets both. The seed decides on the start of the simulator and, if {@code randomActivity} is on, of the network:
   * then every neuron except the inputs starts with a random activation, and output and hidden neurons also with random
   * levels, as in the original ISEE.
   */
  public Trial(Network network, Environment environment, long seed, boolean randomActivity) {
    this.network = network;
    this.environment = environment;
    spec = environment.spec();
    if (network.inputs() != spec.sensors().size() || network.outputs() != spec.motors().size()) {
      throw new IllegalArgumentException(
          "The task has %d sensors and %d motors, but the network has %d inputs and %d outputs"
              .formatted(spec.sensors().size(), spec.motors().size(), network.inputs(), network.outputs()));
    }
    sigmoid = network.genome().transfer() == Transfer.SIGMOID;
    inputs = new double[network.inputs()];
    outputs = new double[network.outputs()];
    motors = new double[network.outputs()];
    network.reset();
    if (randomActivity) {
      // Split, because the simulator may draw its start from a generator with the same seed.
      randomize(network, new SplittableRandom(seed).split());
    }
    sensors = environment.reset(seed);
  }

  /** The ranges and the order of the numbers are those of Net.randomInitActivity in the original ISEE. */
  private static void randomize(Network network, SplittableRandom random) {
    for (int i = 0; i < network.size(); i++) {
      NeuronType type = network.genome().neurons().get(i).type();
      if (type == NeuronType.INPUT) {
        continue;
      }
      double activation = 2 * random.nextDouble() - 1;
      double receptor = 0.5 * random.nextDouble();
      double transmitter = 0.5 * random.nextDouble();
      network.setActivation(i, activation);
      if (type != NeuronType.READ_BUFFER) {
        network.setLevels(i, transmitter, receptor);
      }
    }
  }

  /** One step of the network, then one of the simulator. */
  public void step() {
    if (finished) {
      throw new IllegalStateException("The trial is finished");
    }
    for (int i = 0; i < inputs.length; i++) {
      inputs[i] = spec.sensors().get(i).toUnit(sensors[i]);
    }
    network.step(inputs, outputs);
    for (int i = 0; i < motors.length; i++) {
      motors[i] = spec.motors().get(i).fromUnit(sigmoid ? 2 * outputs[i] - 1 : outputs[i]);
    }
    Step result = environment.step(motors);
    sensors = result.sensors();
    fitness += result.reward();
    finished = result.finished();
    steps++;
  }

  /** Runs to the end and returns the fitness. */
  public double finish() {
    while (!finished) {
      step();
    }
    return fitness;
  }

  /** See {@link Environment#traits}. */
  public List<Double> traits() {
    return environment.traits();
  }

  public Network network() {
    return network;
  }

  /** The present sensor values, in the units of the simulator. */
  public double[] sensors() {
    return sensors.clone();
  }

  /** The motor values of the last step, in the units of the simulator. */
  public double[] motors() {
    return motors.clone();
  }

  public double fitness() {
    return fitness;
  }

  public int steps() {
    return steps;
  }

  public boolean finished() {
    return finished;
  }
}
