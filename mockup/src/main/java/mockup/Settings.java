package mockup;

import java.util.EnumMap;
import java.util.Map;

/** The parameters of the stand-in evolution. */
final class Settings {

  enum Key {
    POPULATION("Selection", "Offspring", "New individuals per generation, on average", 10, 150, 50, 0),
    SELECTION("Selection", "Strength", "0: everyone reproduces equally. High: only the best do", 0, 3, 0.55, 2),
    WEIGHT_STEP("Mutation", "Weight step", "How far a weight moves in one mutation", 0, 1, 0.1, 2),
    INSERT_SYNAPSE("Mutation", "New synapse", "Probability per offspring", 0, 1, 0.3, 2),
    DELETE_SYNAPSE("Mutation", "Lost synapse", "Probability per offspring", 0, 1, 0.2, 2),
    INSERT_NEURON("Mutation", "New neuron", "Probability per offspring", 0, 1, 0.15, 2),
    DELETE_NEURON("Mutation", "Lost neuron", "Probability per offspring", 0, 1, 0.05, 2),
    NEURON_COST("Cost of size", "Per hidden neuron", "Fitness points taken off. Keeps networks small", 0, 10, 0.3, 1),
    SYNAPSE_COST("Cost of size", "Per synapse", "Fitness points taken off", 0, 10, 0.1, 1);

    final String group;
    final String label;
    final String help;
    final double min;
    final double max;
    final double standard;
    final int digits;

    Key(String group, String label, String help, double min, double max, double standard, int digits) {
      this.group = group;
      this.label = label;
      this.help = help;
      this.min = min;
      this.max = max;
      this.standard = standard;
      this.digits = digits;
    }

    double round(double value) {
      double scale = Math.pow(10, digits);
      return Math.round(value * scale) / scale;
    }
  }

  private final Map<Key, Double> values = new EnumMap<>(Key.class);

  Settings() {
    for (Key key : Key.values()) {
      values.put(key, key.standard);
    }
  }

  Settings(Settings other) {
    values.putAll(other.values);
  }

  double get(Key key) {
    return values.get(key);
  }

  void set(Key key, double value) {
    values.put(key, key.round(value));
  }
}
