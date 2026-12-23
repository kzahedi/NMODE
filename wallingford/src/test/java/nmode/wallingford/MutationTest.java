package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.DaleMode;
import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.ProcessMode;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.SynapseType;
import nmode.cholsey.Transfer;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MutationTest {
  private static final NeuronGene INPUT = NeuronGene.of(NeuronType.INPUT);
  private static final NeuronGene OUTPUT = NeuronGene.of(NeuronType.OUTPUT);
  private static final NeuronGene HIDDEN = NeuronGene.of(NeuronType.HIDDEN);
  private static final NeuronGene BUFFER = NeuronGene.of(NeuronType.READ_BUFFER);

  /** Follows 40 lines of descent for 100 generations and checks every genome. */
  private static void evolve(Genome start, Map<String, String> settings, Consumer<Genome> check) {
    var mutation = new Mutation(EvolutionSettings.of(settings));
    for (int line = 0; line < 40; line++) {
      Genome genome = start;
      for (int i = 0; i < 100; i++) {
        genome = mutation.mutate(genome, new SplittableRandom(1000L * line + i));
        check.accept(genome);
      }
    }
  }

  private static Genome genome(SynapseMode mode, NeuronGene... neurons) {
    return new Genome(Transfer.TANH, mode, null, List.of(), List.of(neurons), List.of());
  }

  private static Genome conventional(NeuronGene... neurons) {
    return genome(SynapseMode.CONVENTIONAL, neurons);
  }

  @Test
  void structureStaysValid() {
    int[] largest = new int[1];
    evolve(
        conventional(INPUT, INPUT, OUTPUT, BUFFER),
        Map.of("lostSynapse", "0.2", "lostNeuron", "0.1", "newNeuron", "0.1", "newSynapse", "0.1"),
        g -> {
          assertEquals(2, g.count(NeuronType.INPUT));
          assertEquals(1, g.count(NeuronType.OUTPUT));
          assertEquals(1, g.count(NeuronType.READ_BUFFER));
          largest[0] = Math.max(largest[0], g.count(NeuronType.HIDDEN));
          var pairs = new HashSet<List<Integer>>();
          for (SynapseGene s : g.synapses()) {
            assertNotEquals(NeuronType.INPUT, g.neurons().get(s.target()).type());
            assertNotEquals(NeuronType.READ_BUFFER, g.neurons().get(s.source()).type());
            assertTrue(pairs.add(List.of(s.source(), s.target())), "two synapses between the same neurons");
          }
        });
    assertTrue(largest[0] >= 5, "hidden neurons appear");
  }

  /** Bugs 8 and 13: the original leaves neurons without any connection behind. */
  @Test
  void noNeuronIsIsolated() {
    evolve(conventional(INPUT, OUTPUT), Map.of(), g -> assertEquals(0, isolated(g)));
    int[] found = new int[1];
    evolve(conventional(INPUT, OUTPUT), Map.of("legacy", "true"), g -> found[0] += isolated(g));
    assertTrue(found[0] > 0);
  }

  private static int isolated(Genome g) {
    return (int) IntStream.range(0, g.neurons().size())
        .filter(i -> g.neurons().get(i).type() == NeuronType.HIDDEN)
        .filter(
            i -> g.synapses().stream().noneMatch(s -> s.source() != s.target() && (s.source() == i || s.target() == i)))
        .count();
  }

  /** Bug 14: near the negative limit, the original jumps to the positive one. */
  @Test
  void biasStaysOnItsSideOfTheLimit() {
    Genome start = conventional(OUTPUT.withBias(-9.99));
    var settings = Map.of("biasProbability", "1", "newSynapse", "0", "newNeuron", "0");
    var mutation = new Mutation(EvolutionSettings.of(settings));
    for (int i = 0; i < 1000; i++) {
      double bias = mutation.mutate(start, new SplittableRandom(i)).neurons().getFirst().bias();
      assertTrue(bias > -10 && bias < -8, "bias " + bias);
    }
  }

  @Test
  void limitsHold() {
    evolve(
        conventional(INPUT, OUTPUT),
        Map.of("weightLimit", "1", "biasLimit", "0.5", "kappaProbability", "1", "kappaLimit", "0.3", "weightStep",
            "0.2", "maxHidden", "3"),
        g -> {
          assertTrue(g.count(NeuronType.HIDDEN) <= 3);
          g.neurons().forEach(n -> assertTrue(Math.abs(n.bias()) <= 0.5 && Math.abs(n.kappa()) <= 0.3));
        });
  }

  @Test
  void staticPartsStayAndConsistentOnesAreNotLost() {
    var fixed = HIDDEN.withBias(1).withProcess(ProcessMode.STATIC);
    var kept = HIDDEN.withProcess(ProcessMode.CONSISTENT);
    Genome start =
        Genome.of(
            Transfer.TANH,
            List.of(INPUT, OUTPUT, fixed, kept),
            List.of(
                SynapseGene.of(0, 1, 5).withProcess(ProcessMode.STATIC),
                SynapseGene.of(0, 3, 4).withProcess(ProcessMode.CONSISTENT)));
    boolean[] moved = new boolean[1];
    evolve(
        start,
        Map.of(),
        g -> {
          assertEquals(fixed, g.neurons().get(2));
          assertEquals(ProcessMode.CONSISTENT, g.neurons().get(3).process());
          assertTrue(g.synapses().contains(start.synapses().getFirst()));
          var consistent = g.synapses().stream().filter(s -> s.process() == ProcessMode.CONSISTENT).toList();
          assertEquals(1, consistent.size());
          moved[0] |= consistent.getFirst().strength() != 4;
          assertTrue(g.synapses().stream().noneMatch(s -> s.source() == 2 || s.target() == 2));
        });
    assertTrue(moved[0]);
  }

  /** Bug 9: in the original, dynamic synapses are always inhibitory. */
  @Test
  void dynamicSynapsesHaveBothSigns() {
    var types = new HashSet<SynapseType>();
    evolve(
        genome(SynapseMode.DYNAMIC, INPUT, OUTPUT),
        Map.of("weightProbability", "0"),
        g -> g.synapses().forEach(s -> types.add(s.type())));
    assertEquals(2, types.size());
  }

  @Test
  void dalesRuleHolds() {
    int[] synapses = new int[1];
    evolve(
        genome(SynapseMode.DYNAMIC, INPUT, INPUT, OUTPUT),
        Map.of("dale", "true", "weightProbability", "0.2", "lostSynapse", "0.1"),
        g -> {
          for (SynapseGene s : g.synapses()) {
            DaleMode mode = g.neurons().get(s.source()).dale();
            assertEquals(mode == DaleMode.INHIBITORY ? SynapseType.INHIBITORY : SynapseType.EXCITATORY, s.type());
            assertNotEquals(DaleMode.UNDEFINED, mode);
          }
          synapses[0] = Math.max(synapses[0], g.synapses().size());
        });
    assertTrue(synapses[0] > 5);
  }

  /** Bug 16: in the original, offspring get the parameters of the last one mutated anywhere. */
  @Test
  void ruleParametersAreInherited() {
    var mutation =
        new Mutation(EvolutionSettings.of(Map.of("alphaProbability", "1", "alphaStep", "0.001", "betaMax", "5")));
    Genome parent =
        new NetworkPlan(Transfer.TANH, SynapseMode.DYNAMIC, null, null)
            .first(new nmode.donnington.Spec(List.of(), List.of(new nmode.donnington.Channel("m", -1, 1))),
                EvolutionSettings.of(Map.of("alphaStart", "0.5", "betaStart", "3")))
            .genome();
    Genome child = mutation.mutate(parent, new SplittableRandom(1));
    for (NeuronGene n : child.neurons()) {
      assertEquals(0.5, n.parameters().alpha(), 0.01);
      assertNotEquals(0.5, n.parameters().alpha());
      assertEquals(3, n.parameters().beta());
      assertEquals(child.neurons().getFirst().parameters(), n.parameters());
    }
  }

  @Test
  void parentDoesNotChange() {
    Genome parent = conventional(INPUT, OUTPUT, HIDDEN);
    Genome copy = conventional(INPUT, OUTPUT, HIDDEN);
    Genome child = new Mutation(EvolutionSettings.standard()).mutate(parent, new SplittableRandom(3));
    assertEquals(copy, parent);
    assertFalse(child.equals(parent));
  }
}
