package nmode.wallingford;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.Stream;
import nmode.cholsey.Genome;
import nmode.donnington.Channel;
import nmode.donnington.Spec;
import nmode.wallingford.PlanEditor.Link;
import nmode.wallingford.PlanEditor.Place;
import nmode.wallingford.PlanEditor.Proposal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PlanEditorTest {
  private static final List<String> SENSORS = new ArrayList<>();
  private static final List<String> MOTORS = new ArrayList<>();

  static {
    for (String row : List.of("front", "centre", "rear")) {
      for (String side : List.of("left", "right")) {
        // The middle legs list their joints in another order, as Svenja does.
        for (String joint : row.equals("centre") ? List.of("hip", "ankle", "knee") : List.of("hip", "knee", "ankle")) {
          SENSORS.add("sensor " + row + " " + side + " " + joint);
          MOTORS.add(row + " " + side + " " + joint);
        }
        SENSORS.add("contact " + row + " " + side + " foot");
      }
    }
    SENSORS.addAll(List.of("rear contact", "main contact"));
  }

  private static PlanEditor ant(Proposal proposal) {
    return PlanEditor.propose(SENSORS, MOTORS, proposal);
  }

  private static Place place(PlanEditor editor, String name) {
    return editor.places().stream().filter(p -> p.name().equals(name)).findFirst().orElseThrow();
  }

  @ParameterizedTest
  @CsvSource({"ONE, 2", "PAIRS, 4", "ALL, 7"})
  void findsTheLegs(Proposal proposal, int designs) {
    PlanEditor editor = ant(proposal);
    assertEquals(designs, editor.designs().size());
    assertEquals(7, editor.places().size());
    assertEquals(6, editor.links().size());
    assertEquals(List.of("rear contact", "main contact"), editor.freeSensors());
    assertEquals(List.of(), editor.freeMotors());
    assertEquals(List.of(), editor.plan().problems());
    Place frontLeft = place(editor, "front left");
    Place rearRight = place(editor, "rear right");
    assertTrue(frontLeft.x() < rearRight.x() && frontLeft.y() > rearRight.y());
  }

  @Test
  void theSameJointGoesToTheSameInput() {
    PlanEditor editor = ant(Proposal.ONE);
    List<String> model = place(editor, "front left").motors().stream().map(PlanEditor::withoutPosition).toList();
    for (Place p : editor.places()) {
      if (!p.design().coupling()) {
        assertEquals(model, p.motors().stream().map(PlanEditor::withoutPosition).toList());
      }
    }
  }

  @Test
  void aRobotWithoutLimbsGetsOneModule() {
    PlanEditor editor = PlanEditor.propose(List.of("position", "angle"), List.of("force"), Proposal.PAIRS);
    assertEquals(1, editor.places().size());
    assertEquals(List.of(), editor.plan().problems());
    assertEquals(2, editor.places().getFirst().sensors().size());
  }

  @Test
  void aPlanSurvivesTheEditor() {
    ModulePlan plan = ant(Proposal.PAIRS).plan();
    assertEquals(plan, PlanEditor.of(plan).plan());
  }

  @Test
  void buildsAPlanFromNothing() {
    PlanEditor editor = PlanEditor.propose(List.of("a", "b"), List.of("m", "n"), Proposal.EMPTY);
    Place one = editor.add(false);
    Place two = editor.add(false);
    assertEquals(List.of("module", "module 2"), editor.places().stream().map(Place::name).toList());
    editor.giveMotor(one, "m");
    editor.giveMotor(one, "n");
    editor.giveMotor(two, "n");
    assertEquals(List.of("m"), one.motors());
    editor.giveSensor(one, "a");
    editor.giveSensor(two, "a");
    assertEquals(List.of("b"), editor.freeSensors());
    Link link = editor.connect(one, two);
    assertSame(link, editor.connect(two, one));
    assertNull(editor.connect(one, one));
    editor.setSignals(link, 2, -1);
    assertEquals(List.of(2, 0), List.of(link.there(), link.back()));
    assertEquals(List.of(), editor.plan().problems());
    editor.share(two, one.design());
    assertEquals(1, editor.designs().size());
    assertEquals(2, editor.places(one.design()).size());
    editor.separate(two);
    assertEquals(2, editor.designs().size());
    Place coupling = editor.add(true);
    assertThrows(IllegalArgumentException.class, () -> editor.giveMotor(coupling, "m"));
    assertThrows(IllegalArgumentException.class, () -> editor.share(coupling, one.design()));
    assertNull(editor.connect(coupling, editor.add(true)));
    editor.remove(two);
    assertEquals(List.of(), editor.links());
    assertEquals(List.of("n"), editor.freeMotors());
  }

  private static final Spec SPEC =
      new Spec(
          Stream.concat(SENSORS.stream(), Stream.of("extra")).map(n -> new Channel(n, -1, 1)).toList(),
          MOTORS.stream().map(n -> new Channel(n, -1, 1)).toList());

  /** With networks in all designs. */
  private static PlanEditor grown() {
    PlanEditor editor = ant(Proposal.PAIRS);
    editor.adapt(ModulePlan.names(SPEC.sensors()), ModulePlan.names(SPEC.motors()));
    ModulePlan plan = editor.plan();
    var settings = EvolutionSettings.of(java.util.Map.of("newSynapse", "0.4", "newNeuron", "0.1"));
    Modules modules = NetworkPlan.STANDARD.withModules(plan).first(SPEC, EvolutionSettings.standard()).modules();
    var changes = new ModuleChanges(plan, new Mutation(settings), settings, new SplittableRandom(3));
    for (int i = 0; i < 6; i++) {
      modules = changes.mutate(modules);
    }
    return PlanEditor.of(plan.withStarts(modules.parts().stream().map(Modules.Part::network).toList()));
  }

  private static Genome whole(PlanEditor editor) {
    return NetworkPlan.STANDARD.withModules(editor.plan()).first(SPEC, EvolutionSettings.standard()).genome();
  }

  @Test
  void networksFollowTheChanges() {
    PlanEditor editor = grown();
    Genome before = whole(editor);
    Place left = place(editor, "front left");
    Place right = place(editor, "front right");
    // More in the middle of the list: everything behind it moves, and nothing changes in the network.
    editor.setSignals(editor.links().getFirst(), 2, 3);
    Link link = editor.connect(left, place(editor, "centre left"));
    editor.giveSensor(left, "extra");
    editor.giveSensor(right, "extra");
    assertEquals(List.of(), editor.plan().problems());
    assertEquals(before.synapses().size(), whole(editor).synapses().size());
    // And back again.
    editor.take(left, "extra", false);
    editor.take(right, "extra", false);
    editor.disconnect(link);
    editor.setSignals(editor.links().getFirst(), 1, 1);
    assertEquals(before, whole(editor));

    int synapses = left.design().start().synapses().size();
    editor.take(left, left.sensors().get(2), false);
    editor.take(right, right.sensors().get(2), false);
    assertNotNull(left.design().start());
    assertTrue(left.design().start().synapses().size() < synapses);
    assertEquals(List.of(), editor.plan().problems());
  }

  @Test
  void takesOnlyFittingNetworks() {
    PlanEditor editor = grown();
    Genome front = place(editor, "front left").design().start();
    editor.setStart(place(editor, "rear left").design(), front);
    assertSame(front, place(editor, "rear right").design().start());
    assertThrows(IllegalArgumentException.class, () -> editor.setStart(place(editor, "rhythm").design(), front));
  }

  /** Like the robot W3irdo, whose legs have only numbers. */
  @Test
  void findsNumberedParts() {
    var motors = new java.util.ArrayList<String>();
    var sensors = new java.util.ArrayList<String>();
    for (int leg = 1; leg <= 3; leg++) {
      for (int hinge = 1; hinge <= 5; hinge++) {
        motors.add("leg %d hinge %d".formatted(leg, hinge));
        sensors.add("leg %d hinge %d sensor".formatted(leg, hinge));
      }
    }
    sensors.add("main body contact");
    ModulePlan plan = PlanEditor.propose(sensors, motors, PlanEditor.Proposal.PAIRS).plan();
    assertEquals(List.of("leg 1", "leg 2", "leg 3", "rhythm"), plan.places().stream().map(ModulePlan.Place::name).toList());
    assertEquals(2, plan.designs().size());
    assertEquals(List.of(5, 6, 7, 8, 9), plan.places().get(1).motors());
    assertEquals(List.of(10, 11, 12, 13, 14), plan.places().get(2).sensors());
    assertEquals(List.of(), plan.problems());
    assertEquals(4, PlanEditor.propose(sensors, motors, PlanEditor.Proposal.ALL).plan().designs().size());
  }

  /** Several vehicles, each with a left and a right wheel. */
  @Test
  void aChainHasItsVehiclesAsParts() {
    var motors = new java.util.ArrayList<String>();
    for (String n : List.of("first", "second", "third")) {
      motors.add(n + " left wheel hinge");
      motors.add(n + " right wheel hinge");
    }
    ModulePlan plan = PlanEditor.propose(motors.stream().map(m -> m + " sensor").toList(), motors, PlanEditor.Proposal.PAIRS).plan();
    assertEquals(List.of("first", "second", "third", "rhythm"), plan.places().stream().map(ModulePlan.Place::name).toList());
    assertEquals(List.of(2, 3), plan.places().get(1).sensors());
  }

  @Test
  void takesThePartsOfAnExperiment() {
    var motors = List.of("front left hip", "front left knee", "front right knee", "front right hip", "rear left hip", "rear right hip", "tail");
    var sensors = List.of("angle front left hip", "angle front right hip", "angle rear left hip", "angle rear right hip", "body contact");
    ModulePlan plan = PlanEditor.propose(sensors, motors, List.of("front *", "rear *")).plan();
    assertEquals(
        List.of("front left", "front right", "rear left", "rear right", "body", "rhythm"),
        plan.places().stream().map(ModulePlan.Place::name).toList());
    assertEquals(List.of(3, 2), plan.places().get(1).motors(), "the hip comes first, as on the left side");
    assertEquals(4, plan.designs().size());
    assertEquals(List.of(6), plan.places().get(4).motors());
    assertEquals(List.of(), plan.problems());
    assertThrows(IllegalArgumentException.class, () -> PlanEditor.propose(sensors, motors, List.of("wing *")));
  }
}
