package nmode.reading;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import java.util.Locale;

/** Networks as C99, for robots and other programs. The code computes the same as {@link nmode.cholsey.Network}. */
public final class CExport {
  private CExport() {}

  /**
   * One file without dependencies except {@code math.h}. All names in it start with {@code name}, so several networks
   * fit into one program.
   *
   * @throws IllegalArgumentException if a learning rule changes the network while it runs, or if the name is not
   *     possible in C
   */
  public static String toC(Genome genome, String name) {
    if (!name.matches("[A-Za-z][A-Za-z0-9_]*")) {
      throw new IllegalArgumentException(
          "\"%s\" is not a name for C. Use letters, digits and _, with a letter first".formatted(name));
    }
    if (genome.synapseMode() == SynapseMode.DYNAMIC && genome.learningRule() != null) {
      throw new IllegalArgumentException(
          ("The learning rule \"%s\" changes the weights in every step, and it exists only as Java code. "
                  + "C code with fixed weights would compute something else. Remove the rule to export the network "
                  + "with its start weights")
              .formatted(genome.learningRule()));
    }
    var out = new StringBuilder();
    appendHead(out, genome, name);
    if (genome.count(NeuronType.OUTPUT) + genome.count(NeuronType.HIDDEN) > 0) {
      // Only if needed, because compilers warn about unused functions.
      appendTransfer(out, genome, name);
    }
    appendReset(out, name);
    appendStep(out, genome, name);
    return out.toString();
  }

  private static void appendHead(StringBuilder out, Genome genome, String name) {
    int size = genome.neurons().size();
    String text =
        """
        /*
         * A neural network, exported by NMODE.
         *
         * To use it, #include this file and link with -lm:
         *
         *   NAME_state state;
         *   double in[NAME_inputs], out[NAME_outputs];
         *   NAME_reset(&state);
         *   for (;;) {
         *     ... fill in ...
         *     NAME_step(&state, in, out);
         *     ... use out ...
         *   }
         *
         * Each state is a network of its own.
         */
        #include <math.h>

        #if defined(__clang__)
        /* Joining a multiplication and an addition would change the last digits. gcc does not do it with -std=c99. */
        #pragma STDC FP_CONTRACT OFF
        #endif

        enum { NAME_neurons = %d, NAME_inputs = %d, NAME_outputs = %d };

        typedef struct {
          double activation[%d];
          double output[%d];
        } NAME_state;

        """
            .replace("NAME", name);
    // C has no empty arrays.
    int length = Math.max(1, size);
    out.append(
        String.format(
            Locale.ROOT, text, size, genome.count(NeuronType.INPUT), genome.count(NeuronType.OUTPUT), length, length));
  }

  private static void appendTransfer(StringBuilder out, Genome genome, String name) {
    String body =
        switch (genome.transfer()) {
          case TANH ->
              """
                double a, b;
                if (x > 20) {
                  return 1;
                }
                if (x < -20) {
                  return -1;
                }
                a = exp(x);
                b = exp(-x);
                return (a - b) / (a + b);
              """;
          case SIGMOID ->
              """
                return 1 / (1 + exp(-x));
              """;
        };
    out.append("static double ").append(name).append("_transfer(double x) {\n").append(body).append("}\n\n");
  }

  private static void appendReset(StringBuilder out, String name) {
    out.append(
        """
        /* Back to the start: everything is 0. */
        void NAME_reset(NAME_state *state) {
          int i;
          for (i = 0; i < NAME_neurons; i++) {
            state->activation[i] = 0;
            state->output[i] = 0;
          }
        }

        """
            .replace("NAME", name));
  }

  private static void appendStep(StringBuilder out, Genome genome, String name) {
    out.append("/* One step: takes the values of all inputs and gives those of all outputs. */\n");
    out.append("void NAME_step(NAME_state *state, const double *in, double *out) {\n".replace("NAME", name));
    int[] inputs = genome.indices(NeuronType.INPUT);
    int[] outputs = genome.indices(NeuronType.OUTPUT);
    // A parameter without any use is a warning.
    if (genome.neurons().isEmpty()) {
      line(out, "(void) state;");
    }
    if (inputs.length == 0) {
      line(out, "(void) in;");
    }
    if (outputs.length == 0) {
      line(out, "(void) out;");
    }

    line(out, "/* The inputs take effect at once. */");
    for (int i = 0; i < inputs.length; i++) {
      int n = inputs[i];
      line(out, "state->activation[%d] = in[%d];", n, i);
      line(out, "state->output[%d] = state->activation[%d] + %s;", n, n, genome.neurons().get(n).bias());
    }

    // This can overwrite the old activations, because no neuron sees that of another one.
    line(out, "");
    line(out, "/* All activations, from the outputs of the step before. */");
    for (int n = 0; n < genome.neurons().size(); n++) {
      NeuronGene neuron = genome.neurons().get(n);
      if (neuron.type() == NeuronType.INPUT) {
        continue;
      }
      line(out, "state->activation[%d] = %s * state->activation[%d] + %s;", n, neuron.kappa(), n, neuron.bias());
      for (SynapseGene s : genome.synapses()) {
        if (s.target() == n) {
          line(out, "state->activation[%d] += %s * state->output[%d];", n, literal(genome.weight(s)), s.source());
        }
      }
    }

    line(out, "");
    line(out, "/* All outputs. */");
    for (int n = 0; n < genome.neurons().size(); n++) {
      NeuronGene neuron = genome.neurons().get(n);
      switch (neuron.type()) {
        case INPUT -> {}
        case READ_BUFFER -> line(out, "state->output[%d] = state->activation[%d] + %s;", n, n, neuron.bias());
        case OUTPUT, HIDDEN -> line(out, "state->output[%d] = %s_transfer(state->activation[%d]);", n, name, n);
      }
    }
    for (int i = 0; i < outputs.length; i++) {
      line(out, "out[%d] = state->output[%d];", i, outputs[i]);
    }
    out.append("}\n");
  }

  /** The product of two very large levels can be infinite. All other numbers look the same in Java and C. */
  private static String literal(double weight) {
    return Double.isInfinite(weight) ? (weight > 0 ? "HUGE_VAL" : "-HUGE_VAL") : Double.toString(weight);
  }

  private static void line(StringBuilder out, String format, Object... values) {
    String text = String.format(Locale.ROOT, format, values);
    out.append(text.isEmpty() ? "" : "  ").append(text).append('\n');
  }
}
