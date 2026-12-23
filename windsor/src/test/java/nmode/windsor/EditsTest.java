package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import java.util.List;
import org.junit.jupiter.api.Test;

class EditsTest {
  static final Genome SMALL =
      Genome.of(
          Transfer.TANH,
          List.of(NeuronGene.of(NeuronType.INPUT), NeuronGene.of(NeuronType.OUTPUT).withBias(0.5)),
          List.of(SynapseGene.of(0, 1, 2), SynapseGene.of(1, 1, -1)));

  private final Edits edits = new Edits(SMALL);

  @Test
  void movingASliderIsOneChange() {
    for (int i = 1; i <= 50; i++) {
      edits.weight(0, 2 + i / 10.0);
    }
    edits.done();
    edits.weight(0, 0);
    edits.done();
    assertEquals(1, edits.count());
    edits.undo();
    assertEquals(7, edits.now().synapses().get(0).strength());
    edits.undo();
    assertEquals(SMALL, edits.now());
    assertFalse(edits.canUndo());
    edits.undo();
    assertEquals(SMALL, edits.now());
  }

  @Test
  void differentPlacesAreDifferentChanges() {
    edits.bias(1, 1);
    edits.kappa(1, 0.3);
    edits.weight(1, 4);
    assertEquals(3, edits.count());
    edits.undo();
    assertEquals(SMALL.withNeuron(1, SMALL.neurons().get(1).withBias(1).withKappa(0.3)), edits.now());
    edits.undo();
    edits.undo();
    assertEquals(SMALL, edits.now());
  }

  @Test
  void backAndForthIsNoChange() {
    edits.weight(0, 3);
    edits.weight(0, 2);
    edits.done();
    assertFalse(edits.canUndo());
    edits.weight(0, 2);
    assertFalse(edits.canUndo());
  }

  @Test
  void undoAllCanBeUndone() {
    edits.weight(0, 3);
    edits.bias(0, 1);
    edits.undoAll();
    assertEquals(SMALL, edits.now());
    assertEquals(0, edits.count());
    assertTrue(edits.canUndo());
    edits.undo();
    assertEquals(2, edits.count());
  }
}
