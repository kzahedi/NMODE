package nmode.reading;

import nmode.cholsey.DaleMode;
import nmode.cholsey.NeuronType;
import nmode.cholsey.ProcessMode;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.SynapseType;
import java.util.Map;
import java.util.TreeSet;

/** The words that files use for constants. Written out, so that renaming a constant never changes a file format. */
record Words<E>(Map<String, E> meanings) {
  // These are the same in the old and the new format.
  static final Words<SynapseMode> SYNAPSE_MODE =
      new Words<>(Map.of("conventional", SynapseMode.CONVENTIONAL, "dynamic", SynapseMode.DYNAMIC));
  static final Words<NeuronType> NEURON_TYPE =
      new Words<>(
          Map.of(
              "input", NeuronType.INPUT,
              "output", NeuronType.OUTPUT,
              "read-buffer", NeuronType.READ_BUFFER,
              "hidden", NeuronType.HIDDEN));
  static final Words<SynapseType> SYNAPSE_TYPE =
      new Words<>(Map.of("inhibitory", SynapseType.INHIBITORY, "excitatory", SynapseType.EXCITATORY));
  static final Words<ProcessMode> PROCESS =
      new Words<>(
          Map.of("dynamic", ProcessMode.DYNAMIC, "consistent", ProcessMode.CONSISTENT, "static", ProcessMode.STATIC));
  static final Words<DaleMode> DALE =
      new Words<>(
          Map.of(
              "undefined", DaleMode.UNDEFINED,
              "inhibitory", DaleMode.INHIBITORY,
              "excitatory", DaleMode.EXCITATORY));

  String word(E meaning) {
    for (var entry : meanings.entrySet()) {
      if (entry.getValue() == meaning) {
        return entry.getKey();
      }
    }
    throw new IllegalArgumentException("No word for " + meaning);
  }

  /** @throws IllegalArgumentException with a list of the known words */
  E meaning(String word) {
    E meaning = meanings.get(word);
    if (meaning == null) {
      throw new IllegalArgumentException("\"%s\" is not one of %s".formatted(word, new TreeSet<>(meanings.keySet())));
    }
    return meaning;
  }
}
