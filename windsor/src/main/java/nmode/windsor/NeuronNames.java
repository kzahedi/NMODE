package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;
import nmode.donnington.Channel;
import nmode.donnington.Spec;
import java.util.Map;

/** Names for neurons and for the values of a simulator. */
final class NeuronNames {
  /** The poles name their values like variables. */
  private static final Map<String, String> PLAIN =
      Map.of("x", "Position", "x speed", "Speed", "angle", "Angle", "angle speed", "Rotation");

  private NeuronNames() {}

  static boolean fit(Genome genome, Spec spec) {
    return genome.count(NeuronType.INPUT) == spec.sensors().size()
        && genome.count(NeuronType.OUTPUT) == spec.motors().size();
  }

  /** One name for each neuron. Inputs and outputs have those of the simulator, if there is one and it fits. */
  static String[] of(Genome genome, Spec spec) {
    boolean known = spec != null && fit(genome, spec);
    String[] names = new String[genome.neurons().size()];
    int[] count = new int[NeuronType.values().length];
    for (int i = 0; i < names.length; i++) {
      NeuronType type = genome.neurons().get(i).type();
      int number = count[type.ordinal()]++;
      names[i] =
          switch (type) {
            case INPUT -> known ? channel(spec.sensors().get(number)) : "Input " + (number + 1);
            case OUTPUT -> known ? channel(spec.motors().get(number)) : "Output " + (number + 1);
            case HIDDEN -> "Hidden " + (number + 1);
            case READ_BUFFER -> "Buffer " + (number + 1);
          };
    }
    return names;
  }

  static String channel(Channel channel) {
    String name = channel.name();
    String number = "";
    int space = name.lastIndexOf(' ');
    if (space > 0 && name.substring(space + 1).matches("\\d+")) {
      number = name.substring(space);
      name = name.substring(0, space);
    }
    return PLAIN.getOrDefault(name, Words.label(name)) + number;
  }

  /** With its unit, which only the poles have. */
  static String value(Channel channel, double value, boolean pole) {
    if (!pole) {
      return Words.number(value, 2);
    }
    String name = channel.name();
    if (name.startsWith("angle speed")) {
      return Words.number(Math.toDegrees(value), 0) + " \u00b0/s";
    }
    if (name.startsWith("angle")) {
      return Words.number(Math.toDegrees(value), 1) + "\u00b0";
    }
    return Words.number(value, 2) + (name.equals("force") ? " N" : name.equals("x") ? " m" : " m/s");
  }
}
