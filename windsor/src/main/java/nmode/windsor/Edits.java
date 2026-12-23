package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import java.util.ArrayDeque;
import java.util.Deque;

/** Changes made by hand to a network, with undo. Moving a slider counts as one change, however long it takes. */
final class Edits {
  private final Genome original;
  private final Deque<Genome> past = new ArrayDeque<>();
  private Genome now;
  private String moving = "";

  Edits(Genome original) {
    this.original = original;
    now = original;
  }

  Genome original() {
    return original;
  }

  Genome now() {
    return now;
  }

  void bias(int neuron, double value) {
    change("bias " + neuron, now.withNeuron(neuron, now.neurons().get(neuron).withBias(value)));
  }

  void kappa(int neuron, double value) {
    change("kappa " + neuron, now.withNeuron(neuron, now.neurons().get(neuron).withKappa(value)));
  }

  void weight(int synapse, double value) {
    change("weight " + synapse, now.withSynapse(synapse, now.synapses().get(synapse).withStrength(value)));
  }

  /** Several values at once, as one change. The network must have the same structure. */
  void all(Genome next) {
    done();
    change("several", next);
    done();
  }

  private void change(String what, Genome next) {
    if (next.equals(now)) {
      return;
    }
    if (!what.equals(moving)) {
      past.push(now);
      moving = what;
    }
    now = next;
  }

  /** The slider was let go. The next change is a new one, also if it is at the same place. */
  void done() {
    moving = "";
    if (now.equals(past.peek())) {
      past.pop();
    }
  }

  boolean canUndo() {
    return !past.isEmpty();
  }

  /** Takes back the last change. */
  void undo() {
    done();
    if (canUndo()) {
      now = past.pop();
    }
  }

  /** Back to the network as it was. This can be undone too. */
  void undoAll() {
    done();
    change("everything", original);
    done();
  }

  /** How many values differ from the original. */
  int count() {
    int count = 0;
    for (int i = 0; i < now.neurons().size(); i++) {
      NeuronGene a = original.neurons().get(i);
      NeuronGene b = now.neurons().get(i);
      count += (a.bias() != b.bias() ? 1 : 0) + (a.kappa() != b.kappa() ? 1 : 0);
    }
    for (int i = 0; i < now.synapses().size(); i++) {
      count += original.synapses().get(i).strength() != now.synapses().get(i).strength() ? 1 : 0;
    }
    return count;
  }
}
