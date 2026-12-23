package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class EvolutionTest {
  private static final Map<String, String> SMALL_COSTS =
      Map.of("neuronCost", "0.1", "synapseCost", "0.1", "lostSynapse", "0.2");

  private static RunConfig config(Follow task, long seed, NetworkPlan network, Map<String, String> settings) {
    return new RunConfig(
        seed, task, new Values(task.parameters(), Map.of()), network, EvolutionSettings.of(settings));
  }

  private static List<Generation> run(RunConfig config, int threads, int generations) throws InterruptedException {
    try (var evolution = new Evolution(config, threads)) {
      return run(evolution, generations);
    }
  }

  private static List<Generation> run(Evolution evolution, int generations) throws InterruptedException {
    var all = new ArrayList<Generation>();
    for (int i = 0; i < generations; i++) {
      all.add(evolution.next());
    }
    return all;
  }

  @ParameterizedTest
  @EnumSource(SynapseMode.class)
  void resultDoesNotDependOnTheNumberOfThreads(SynapseMode mode) throws InterruptedException {
    RunConfig config = config(new Follow(), 5, new NetworkPlan(Transfer.TANH, mode, null, null), SMALL_COSTS);
    List<Generation> one = run(config, 1, 15);
    assertEquals(one, run(config, 7, 15));
    assertNotEquals(one, run(config(new Follow(), 6, NetworkPlan.STANDARD, SMALL_COSTS), 1, 15));
  }

  @Test
  void learnsTheTask() throws InterruptedException {
    for (Transfer transfer : Transfer.values()) {
      var plan = new NetworkPlan(transfer, SynapseMode.CONVENTIONAL, null, null);
      List<Generation> all = run(config(new Follow(), 1, plan, SMALL_COSTS), 4, 60);
      assertTrue(all.getFirst().mean(Individual::fitness) < 85);
      assertTrue(all.getLast().fittest().fitness() > 93, transfer + ": " + all.getLast().fittest().fitness());
    }
  }

  @Test
  void goesOnFromASavedStateAsIfNothingHappened() throws InterruptedException {
    RunConfig config = config(new Follow(), 5, NetworkPlan.STANDARD, SMALL_COSTS);
    List<Generation> whole = run(config, 2, 12);
    try (var first = new Evolution(config, 2)) {
      run(first, 5);
      try (var second = new Evolution(config, first.state(), 3)) {
        assertEquals(whole.subList(5, 12), run(second, 7));
      }
    }
  }

  @Test
  void changedSettingsCountFromTheNextGenerationAndCanBeRepeated() throws InterruptedException {
    RunConfig config = config(new Follow(), 5, NetworkPlan.STANDARD, SMALL_COSTS);
    try (var evolution = new Evolution(config, 2)) {
      List<Generation> all = new ArrayList<>(run(evolution, 3));
      evolution.change(config.evolution().with("populationSize", "200"));
      all.addAll(run(evolution, 3));
      assertTrue(all.get(2).individuals().size() < 120);
      assertTrue(all.get(5).individuals().size() > 180);
      assertEquals(all, run(evolution.config(), 5, 6));
    }
  }

  @Test
  void everyoneHasAKnownParent() throws InterruptedException {
    List<Generation> all = run(config(new Follow(), 5, NetworkPlan.STANDARD, Map.of()), 4, 10);
    var known = new java.util.HashMap<Long, Integer>();
    known.put(0L, 0);
    for (Generation g : all) {
      var now = new java.util.HashMap<Long, Integer>();
      for (Individual i : g.individuals()) {
        now.put(i.id(), i.offspring());
        if (i.born() == g.number()) {
          assertTrue(known.containsKey(i.parent()));
        } else {
          assertTrue(known.containsKey(i.id()));
        }
      }
      known = now;
    }
  }

  private static List<Individual> first(Map<String, String> more) throws InterruptedException {
    var settings = new java.util.HashMap<>(SMALL_COSTS);
    settings.putAll(more);
    return run(config(new Follow(), 5, NetworkPlan.STANDARD, settings), 3, 1).getFirst().individuals();
  }

  private static Map<Long, Double> fitness(List<Individual> all) {
    return all.stream().collect(java.util.stream.Collectors.toMap(Individual::id, Individual::fitness));
  }

  @Test
  void worstStartCanCountInsteadOfTheAverage() throws InterruptedException {
    Map<Long, Double> one = fitness(first(Map.of("trials", "1")));
    Map<Long, Double> mean = fitness(first(Map.of("trials", "4")));
    Map<Long, Double> worst = fitness(first(Map.of("trials", "4", "worstWeight", "1")));
    Map<Long, Double> half = fitness(first(Map.of("trials", "4", "worstWeight", "0.5")));
    assertNotEquals(mean, worst);
    for (long id : mean.keySet()) {
      assertTrue(worst.get(id) <= mean.get(id) && worst.get(id) <= one.get(id));
      assertEquals((mean.get(id) + worst.get(id)) / 2, half.get(id), 1e-9);
    }
  }

  @Test
  void screeningTestsOnlyTheBetterHalfCompletely() throws InterruptedException {
    Map<Long, Double> one = fitness(first(Map.of("trials", "1")));
    Map<Long, Double> all = fitness(first(Map.of("trials", "4")));
    Map<Long, Double> screened = fitness(first(Map.of("trials", "4", "screening", "true")));
    List<Long> order = one.keySet().stream().sorted((a, b) -> Double.compare(one.get(b), one.get(a))).toList();
    int half = (order.size() + 1) / 2;
    double lowest = order.stream().limit(half).mapToDouble(all::get).min().orElseThrow();
    for (int i = 0; i < order.size(); i++) {
      long id = order.get(i);
      if (one.get(id).equals(one.get(order.get(half - 1))) || one.get(id).equals(one.get(order.get(half)))) {
        continue; // Equal ones at the border can be on either side.
      }
      assertEquals(i < half ? all.get(id) : Math.min(one.get(id), lowest), screened.get(id), 1e-9);
    }
    var settings = Map.of("trials", "3", "screening", "true", "worstWeight", "0.5");
    RunConfig config = config(new Follow(), 5, NetworkPlan.STANDARD, settings);
    assertEquals(run(config, 1, 8), run(config, 7, 8));
  }

  @Test
  void crashedSimulatorIsReplacedOnce() throws InterruptedException {
    var stable = new Follow();
    List<Generation> expected = run(config(stable, 5, NetworkPlan.STANDARD, SMALL_COSTS), 1, 5);
    var crashing = new Follow();
    crashing.failEvery = 777;
    assertEquals(expected, run(config(crashing, 5, NetworkPlan.STANDARD, SMALL_COSTS), 1, 5));
    assertTrue(crashing.created.get() > 2);
    assertEquals(crashing.created.get(), crashing.closed.get());

    var broken = new Follow();
    broken.failEvery = 1;
    var e =
        assertThrows(
            IllegalStateException.class, () -> run(config(broken, 5, NetworkPlan.STANDARD, SMALL_COSTS), 3, 1));
    assertTrue(e.getMessage().contains("simulator crashed"));
    // The error does not wait for the other threads, so they may still be closing theirs.
    for (int i = 0; i < 1000 && broken.created.get() != broken.closed.get(); i++) {
      Thread.sleep(10);
    }
    assertEquals(broken.created.get(), broken.closed.get());
  }

  @Test
  void simulatorsInUseAreClosedWhenTheEvolutionIsStopped() throws InterruptedException {
    var slow = new Follow();
    var evolution = new Evolution(config(slow, 5, NetworkPlan.STANDARD, Map.of("trials", "10000")), 3);
    var worker =
        Thread.ofPlatform()
            .start(() -> assertThrows(InterruptedException.class, evolution::next));
    while (slow.created.get() < 3) {
      Thread.sleep(1);
    }
    worker.interrupt();
    worker.join();
    evolution.close();
    long end = System.nanoTime() + 20_000_000_000L;
    while (slow.closed.get() < slow.created.get() && System.nanoTime() < end) {
      Thread.sleep(1);
    }
    assertEquals(slow.created.get(), slow.closed.get());
  }

  @Test
  void startNetworkMustFitTheTask() {
    Genome two =
        Genome.of(
            Transfer.TANH,
            List.of(
                NeuronGene.of(NeuronType.INPUT), NeuronGene.of(NeuronType.INPUT), NeuronGene.of(NeuronType.OUTPUT)),
            List.of());
    RunConfig config = config(new Follow(), 1, NetworkPlan.from(two), Map.of());
    var e = assertThrows(IllegalArgumentException.class, () -> new Evolution(config, 1));
    assertTrue(e.getMessage().contains("2 inputs"));
  }

  @Test
  void neverDiesOut() throws InterruptedException {
    var settings = Map.of("populationSize", "1", "keepBest", "0");
    for (int seed = 0; seed < 20; seed++) {
      for (Generation g : run(config(new Follow(), seed, NetworkPlan.STANDARD, settings), 1, 20)) {
        assertTrue(!g.individuals().isEmpty());
      }
    }
  }

  @Test
  void onlyTheSameRobotCanGoOn() {
    var pole = nmode.donnington.Tasks.named("pole");
    var values = new nmode.donnington.Values(pole.parameters(), Map.of("steps", "5"));
    var config = new RunConfig(1, pole, values, NetworkPlan.STANDARD, EvolutionSettings.standard());
    try (var evolution = new Evolution(config, 1)) {
      evolution.change(values.with("steps", "9"), config.evolution());
      assertEquals("9", evolution.config().taskAt(1).text("steps"));
      assertThrows(
          IllegalArgumentException.class, () -> evolution.change(values.with("segments", "2"), config.evolution()));
      assertEquals("9", evolution.config().taskAt(1).text("steps"));
    }
  }
}
