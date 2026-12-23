package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.cholsey.Network;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import nmode.cholsey.SynapseMode;
import nmode.cholsey.Transfer;
import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.donnington.Trial;
import nmode.donnington.Values;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PlayerTest {
  private static final Task POLE = Tasks.named("pole");

  private final Lab lab = new Lab();
  private final Player player = new Player();

  @AfterEach
  void close() {
    player.close();
    assertEquals(0, lab.open.get());
  }

  private static Values values(Task task, Map<String, String> settings) {
    return new Values(task.parameters(), settings);
  }

  private static Subject subject(Genome genome, Task task, Map<String, String> settings) {
    return new Subject("test", "test", genome, task, values(task, settings), true, 7, "7");
  }

  /** A network for a pole with this many inputs that pushes towards the lean. */
  private static Genome balancer(int inputs) {
    var neurons = new java.util.ArrayList<NeuronGene>();
    for (int i = 0; i < inputs; i++) {
      neurons.add(NeuronGene.of(NeuronType.INPUT));
    }
    neurons.add(NeuronGene.of(NeuronType.OUTPUT));
    return Genome.of(
        Transfer.TANH, neurons, List.of(SynapseGene.of(1, inputs, 3), SynapseGene.of(inputs - 1, inputs, 1)));
  }

  private Frame load(Subject subject) {
    player.load(subject, subject.genome());
    player.settle();
    return player.frame();
  }

  @Test
  void playsToTheSameResultAsATrial() throws Exception {
    Subject subject = subject(balancer(4), POLE, Map.of("steps", "300"));
    double expected;
    try (var environment = POLE.create(subject.settings())) {
      expected = new Trial(new Network(subject.genome()), environment, 7, true).finish();
    }
    Frame start = load(subject);
    assertEquals(0, start.steps());
    assertFalse(start.playing());
    player.speed(100);
    player.play();
    Lab.until("it ends", () -> player.frame().finished());
    assertEquals(expected, player.frame().fitness());
    assertFalse(player.frame().playing());
    player.play(); // Again from the start.
    Lab.until("it ends again", () -> player.frame().finished() && !player.frame().playing());
    assertEquals(expected, player.frame().fitness());
  }

  @Test
  void singleStepsPauseAndNewStarts() {
    load(subject(balancer(4), POLE, Map.of()));
    double x = player.frame().pole().x();
    player.play();
    player.step();
    player.settle();
    int now = player.frame().steps();
    player.step();
    player.step();
    player.settle();
    assertEquals(now + 2, player.frame().steps());
    assertFalse(player.frame().playing());
    player.restart(8);
    player.settle();
    assertEquals(0, player.frame().steps());
    assertEquals(8, player.frame().seed());
    assertNotEquals(x, player.frame().pole().x());
    player.restart(7);
    player.settle();
    assertEquals(x, player.frame().pole().x());
  }

  @Test
  void speedIsKept() throws Exception {
    load(subject(balancer(4), POLE, Map.of("steps", "100000", "angleLimit", "90")));
    player.play();
    Thread.sleep(500);
    player.pause();
    player.settle();
    // At most: a busy machine may be slower.
    int steps = player.frame().steps();
    assertTrue(steps > 5 && steps <= 80, steps + " steps in half a second");
  }

  @Test
  void changesReachTheRunningNetworkAtOnceAndStayAfterANewStart() {
    Genome genome = EditsTest.SMALL;
    load(subject(genome, lab, Map.of("steps", "100")));
    player.step();
    player.settle();
    Genome changed = genome.withSynapse(0, genome.synapses().get(0).withStrength(0))
        .withSynapse(1, genome.synapses().get(1).withStrength(0))
        .withNeuron(1, genome.neurons().get(1).withBias(0.25).withKappa(0));
    player.change(changed);
    player.step();
    player.settle();
    assertEquals(4 * Math.tanh(0.25), player.frame().motors()[0], 1e-12);
    player.change(genome);
    player.change(changed.withNeuron(1, changed.neurons().get(1).withKappa(1)));
    player.step();
    player.settle();
    assertEquals(4 * Math.tanh(0.5), player.frame().motors()[0], 1e-12);
    player.change(changed);
    player.restart(3);
    player.step();
    player.settle();
    assertEquals(4 * Math.tanh(0.25), player.frame().motors()[0], 1e-12);
  }

  @Test
  void networkThatDoesNotFitIsAProblemAndTheNextOneWorks() {
    Frame frame = load(subject(balancer(3), POLE, Map.of()));
    assertTrue(frame.problem().contains("4 sensors") && frame.problem().contains("3 inputs"), frame.problem());
    player.play();
    player.step();
    player.restart(3);
    player.push(1);
    player.settle();
    assertFalse(player.frame().playing());
    assertEquals("", load(subject(balancer(4), POLE, Map.of())).problem());
    frame = load(subject(balancer(4), POLE, Map.of("startAngle", "20")));
    assertTrue(frame.problem().startsWith("startAngle "), frame.problem());
  }

  @Test
  void crashWhilePlayingIsAProblem() throws Exception {
    load(subject(EditsTest.SMALL, lab, Map.of("steps", "1000")));
    player.play();
    lab.broken = true;
    Lab.until("it fails", () -> !player.frame().problem().isEmpty());
    assertEquals("The simulator crashed", player.frame().problem());
    lab.broken = false;
    player.restart(1);
    player.step();
    player.settle();
    assertEquals(1, player.frame().steps());
    assertEquals("", player.frame().problem());
  }

  @Test
  void pushIsAddedToTheMotorButNotShownAsWhatTheNetworkWanted() {
    Genome silent = Genome.of(Transfer.TANH, balancer(4).neurons(), List.of());
    var subject = new Subject("t", "t", silent, POLE, values(POLE, Map.of()), false, 7, "7");
    load(subject);
    player.push(4);
    player.step();
    player.settle();
    assertEquals(4, player.frame().pole().force());
    assertEquals(0, player.frame().motors()[0]);
    player.push(50);
    player.step();
    player.settle();
    assertEquals(10, player.frame().pole().force());
    player.push(0);
    player.step();
    player.settle();
    assertEquals(0, player.frame().pole().force());
  }

  @Test
  void everyPoleHasADrawingAndOtherTasksHaveNone() {
    for (int segments : new int[] {1, 2, 3, 10}) {
      Frame frame = load(subject(balancer(2 * segments + 2), POLE, Map.of("segments", "" + segments)));
      assertEquals(segments, frame.pole().angles().length);
    }
    PoleState old = load(subject(balancer(4), Tasks.named("old-pole"), Map.of())).pole();
    assertEquals(2.4, old.track());
    assertEquals(Math.PI / 12, old.angleLimit());
    assertEquals(10, old.maxForce());
    assertNull(load(subject(EditsTest.SMALL, lab, Map.of())).pole());
  }

  @Test
  void tracesHaveTheLastSteps() {
    load(subject(EditsTest.SMALL, lab, Map.of("steps", "5000")));
    float[] values = new float[Traces.STEPS];
    assertEquals(0, player.traces().copy(0, values));
    double[] motors = new double[3];
    for (int i = 0; i < 3; i++) {
      player.step();
      player.settle();
      motors[i] = player.frame().motors()[0];
    }
    assertEquals(3, player.traces().copy(1, values));
    assertArrayEquals(
        new float[] {(float) motors[0], (float) motors[1], (float) motors[2]},
        new float[] {values[0], values[1], values[2]});
    for (int i = 0; i < Traces.STEPS; i++) {
      player.step();
    }
    player.settle();
    assertEquals(Traces.STEPS, player.traces().copy(0, values));
    assertEquals((float) player.frame().sensors()[0], values[Traces.STEPS - 1]);
    assertEquals(0, player.traces().copy(99, values));
  }

  @Test
  void dynamicNetworksRunButTheirWeightsAreLeftAlone() {
    Genome dynamic =
        new Genome(
            Transfer.TANH, SynapseMode.DYNAMIC, null, List.of(), EditsTest.SMALL.neurons(),
            EditsTest.SMALL.synapses());
    load(subject(dynamic, lab, Map.of()));
    player.change(dynamic.withSynapse(0, dynamic.synapses().get(0).withStrength(9)));
    player.step();
    player.settle();
    assertEquals("", player.frame().problem());
    assertEquals(1, player.frame().steps());
  }
}
