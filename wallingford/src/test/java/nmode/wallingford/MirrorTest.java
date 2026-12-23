package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.Transfer;
import nmode.donnington.Channel;
import nmode.donnington.Spec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class MirrorTest {
  /** Two legs with two joints each, not in the same order, and one sensor in the middle. */
  private static final Spec SPEC =
      new Spec(
          channels("left hip", "left knee", "tilt", "right hip", "right knee"),
          channels("left hip", "left knee", "right knee", "right hip"));

  private static final Mirror MIRROR = Mirror.of(SPEC, "left", "right");

  private static List<Channel> channels(String... names) {
    return Stream.of(names).map(n -> new Channel(n, -1, 1)).toList();
  }

  private static Genome empty() {
    return NetworkPlan.STANDARD.first(SPEC, EvolutionSettings.standard()).genome();
  }

  /** Many mutations of one side. */
  private static Genome grown(long seed) {
    var mutation =
        new Mutation(EvolutionSettings.of(Map.of("connectivity", "0.5", "newSynapse", "0.2", "newNeuron", "0.3")));
    var random = new SplittableRandom(seed);
    Genome genome = empty();
    for (int i = 0; i < 30; i++) {
      genome = MIRROR.full(mutation.mutate(MIRROR.half(genome), random));
    }
    return genome;
  }

  @Test
  void findsThePairsByName() {
    assertEquals(List.of(new Mirror.Pair(0, 3), new Mirror.Pair(1, 4)), MIRROR.inputs());
    assertEquals(List.of(new Mirror.Pair(0, 3), new Mirror.Pair(1, 2)), MIRROR.outputs());
  }

  @Test
  void halfAndFullUndoEachOther() {
    for (int seed = 0; seed < 50; seed++) {
      Genome genome = grown(seed);
      assertTrue(genome.count(NeuronType.HIDDEN) % 2 == 0 && genome.synapses().size() % 2 == 0);
      assertEquals(genome, MIRROR.full(MIRROR.half(genome)));
      MIRROR.check(genome);
    }
  }

  /** If the sensors change sides, the motors change sides. */
  @Test
  void bothSidesBehaveTheSame() {
    int moved = 0;
    for (int seed = 0; seed < 50; seed++) {
      var one = new Network(grown(seed), null);
      var other = new Network(grown(seed), null);
      var random = new SplittableRandom(seed);
      double[] a = new double[4];
      double[] b = new double[4];
      for (int t = 0; t < 100; t++) {
        double[] s = random.doubles(5, -1, 1).toArray();
        one.step(s, a);
        other.step(new double[] {s[3], s[4], s[2], s[0], s[1]}, b);
        assertArrayEquals(a, new double[] {b[3], b[2], b[1], b[0]}, 1e-9);
        moved += a[0] != a[3] ? 1 : 0;
      }
    }
    assertTrue(moved > 1000);
  }

  /** The other side counts with its output, one step later. */
  @Test
  void sidesHearEachOther() {
    Genome half = MIRROR.half(empty());
    assertEquals(5, half.count(NeuronType.INPUT));
    assertEquals(2, half.count(NeuronType.OUTPUT));
    // Input 3 of a side is the hip of the other side, output 5 is its own hip.
    Genome full = MIRROR.full(half.with(half.neurons(), List.of(SynapseGene.of(3, 5, -2))));
    assertEquals(List.of(SynapseGene.of(8, 5, -2), SynapseGene.of(5, 8, -2)), full.synapses());
  }

  @Test
  void differentSidesAreRefused() {
    var genome = empty();
    var lame = genome.with(genome.neurons(), List.of(SynapseGene.of(0, 5, 1)));
    assertThrows(IllegalArgumentException.class, () -> MIRROR.check(lame));
    var crossing = genome.with(genome.neurons(), List.of(SynapseGene.of(3, 5, 1), SynapseGene.of(0, 8, 1)));
    assertThrows(IllegalArgumentException.class, () -> MIRROR.check(crossing));
    var neurons = new ArrayList<>(genome.neurons());
    neurons.add(NeuronGene.of(NeuronType.HIDDEN));
    assertThrows(
        IllegalArgumentException.class, () -> MIRROR.check(Genome.of(Transfer.TANH, neurons, List.of())));
    assertThrows(IllegalArgumentException.class, () -> Mirror.of(SPEC, "up", "down"));
    var alone = new Spec(channels("left eye"), channels("left hip", "right hip"));
    assertThrows(IllegalArgumentException.class, () -> Mirror.of(alone, "left", "right"));
  }

  @Test
  void configurationKeepsTheMirror() throws Exception {
    var config =
        new RunConfig(
            1,
            new Follow(),
            new nmode.donnington.Values(new Follow().parameters(), Map.of()),
            NetworkPlan.STANDARD.withMirror(MIRROR),
            EvolutionSettings.standard());
    RunConfig read = RunFolder.readConfig(RunFolder.configText(config), "test", name -> new Follow());
    assertEquals(MIRROR, read.network().mirror());
  }
}
