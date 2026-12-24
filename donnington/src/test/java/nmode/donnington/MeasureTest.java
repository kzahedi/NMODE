package nmode.donnington;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MeasureTest {
  private static final double RATE = 50;
  private static final List<Channel> SENSORS =
      List.of(new Channel("foot left", 0, 1), new Channel("foot right", 0, 1), new Channel("position 1", -1e5, 1e5));

  /** The result after 1000 steps; at 0 is the start. */
  private static double result(Calculation c, IntToDoubleFunction... sensors) {
    Calculation.Collector collector = c.collector();
    collector.start(at(0, sensors), SENSORS.subList(0, sensors.length), RATE);
    for (int t = 1; t <= 1000; t++) {
      collector.add(at(t, sensors));
    }
    return collector.result(1000 / RATE);
  }

  private static double[] at(int t, IntToDoubleFunction... sensors) {
    double[] values = new double[sensors.length];
    for (int i = 0; i < values.length; i++) {
      values[i] = sensors[i].applyAsDouble(t);
    }
    return values;
  }

  @Test
  void calculatesWhatItSays() {
    IntToDoubleFunction foot = t -> t % 50 < 20 ? 1 : 0; // Once per second, 40% of the time.
    IntToDoubleFunction other = t -> 1 - foot.applyAsDouble(t);
    IntToDoubleFunction still = t -> 0.3;
    IntToDoubleFunction way = t -> 2 + 0.003 * t;
    IntToDoubleFunction sine = t -> 0.5 + 0.5 * Math.sin(2 * Math.PI * t / 50);
    assertEquals(0.4, result(Calculation.AVERAGE, foot), 1e-9);
    assertEquals(0.5, result(Calculation.SHARE_ON, foot, other), 1e-9);
    assertEquals(1, result(Calculation.TIMES_ON, foot), 0.05);
    assertEquals(0.5, result(Calculation.TIMES_ON, foot, still), 0.05);
    assertEquals(2, result(Calculation.TURNS, sine), 0.1);
    assertEquals(0, result(Calculation.TURNS, t -> 0.5 + 0.005 * (t % 2)), 1e-9);
    assertEquals(0.15, result(Calculation.SPEED, way), 1e-9);
    assertEquals(1, result(Calculation.RANGE, sine), 0.01);
    assertEquals(Math.sqrt(0.125), result(Calculation.SPREAD, sine), 1e-6);
    assertEquals(3, result(Calculation.CHANGE, way), 1e-9);
    assertEquals(5, result(Calculation.DISTANCE, t -> 0.003 * t, t -> -0.004 * t), 1e-9);
    assertEquals(1.5, result(Calculation.MEAN_DISTANCE, way), 0.01);
    assertTrue(result(Calculation.RHYTHM, sine) > 0.98);
    assertEquals(0, result(Calculation.RHYTHM, still), 1e-9);
    assertEquals(0, result(Calculation.ENTROPY, still), 1e-9);
    assertEquals(1, result(Calculation.ENTROPY, t -> t % 100 / 100.0), 0.01);
    assertEquals(-1, result(Calculation.TOGETHER, foot, other), 1e-9);
    assertEquals(1, result(Calculation.TOGETHER, foot, foot), 1e-9);
    assertEquals(0, result(Calculation.TOGETHER, foot, still), 1e-9);
  }

  @Test
  void isReadAndWritten() {
    String text = "Ground contact = share on (foot*, position 1) 0..1; Way = distance (position 1) -2.5..1e1;";
    List<Measure> all = Measure.parse(text);
    assertEquals(2, all.size());
    assertEquals(new Measure("Way", Calculation.DISTANCE, List.of("position 1"), -2.5, 10), all.get(1));
    assertEquals(all, Measure.parse(Measure.text(all)));
    assertEquals(-1, Measure.parse("A = together (foot*)").getFirst().from());
    assertEquals(List.of(), Measure.parse(" "));
    assertEquals(3, all.getFirst().find(SENSORS).length);
    assertEquals(1, new Measure("A", Calculation.AVERAGE, List.of("*left"), 0, 1).find(SENSORS).length);
    assertThrows(
        IllegalArgumentException.class, () -> new Measure("A", Calculation.AVERAGE, List.of("tail"), 0, 1).find(SENSORS));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "nothing", "= average (a)", "A = average ()", "A = average (a,)", "A = dance (a)", "A = average (a) 1..1",
        "A = average (a) ..", "A = average (a) 1..x", "A = average (a); A = range (b)", "A:B = average (a)"
      })
  void mistakesAreFound(String text) {
    var parameter = Parameter.measures("measures", "");
    assertTrue(
        assertThrows(IllegalArgumentException.class, () -> parameter.check(text)).getMessage().startsWith("measures: "));
  }

  @Test
  void axesGoThereAndBack() {
    for (var trait : List.of(new Trait("a", -1, 3, false), new Trait("b", 0, 0.5, true))) {
      assertEquals(0.4, trait.value(trait.share(0.4)), 1e-9);
      assertEquals(trait.open() ? 0.5 : 1, trait.share(trait.to()), 1e-9);
      assertEquals(0, trait.share(trait.from() - 1), 1e-9);
    }
  }

  private static Values pole(String... settings) {
    var given = new HashMap<String, String>();
    given.put("steps", "50");
    for (int i = 0; i < settings.length; i += 2) {
      given.put(settings[i], settings[i + 1]);
    }
    return new Values(Tasks.named("pole").parameters(), given);
  }

  private static double fitness(Environment e) {
    e.reset(3);
    double sum = 0;
    for (int t = 0; ; t++) {
      Step step = e.step(new double[] {t % 4 < 2 ? 2 : -2});
      sum += step.reward();
      if (step.finished()) {
        return sum;
      }
    }
  }

  @Test
  void anyTaskCanBeMeasuredAndScored() {
    Task task = Tasks.named("pole");
    var plain = task.create(pole());
    assertTrue(plain instanceof SegmentedPole);
    assertEquals(List.of(), plain.traits());
    assertEquals(List.of(), task.traits(pole()));
    double without = fitness(plain);
    String sensor = plain.spec().sensors().getFirst().name();
    String measures = "Range = range (" + sensor + ") 0..2; Middle = average (" + sensor + ") -10..10";

    Values seen = pole("measures", measures);
    var measured = task.create(seen);
    assertEquals(without, fitness(measured), 1e-9);
    assertEquals(2, measured.traits().size());
    assertEquals(List.of("Range", "Middle"), task.traits(seen).stream().map(Trait::name).toList());
    double range = task.traits(seen).getFirst().value(measured.traits().getFirst());
    assertTrue(range > 0);
    assertTrue(measured.inner() instanceof SegmentedPole);

    double more = fitness(task.create(pole("measures", measures, "score", "Range: 100")));
    assertEquals(without + 100 * range, more, 1e-6);
    double less = fitness(task.create(pole("measures", measures, "factors", "Range: 0.5")));
    assertEquals(without * (0.5 + 0.5 * range / 2), less, 1e-6);
    // A second trial begins anew.
    fitness(measured);
    assertEquals(range, task.traits(seen).getFirst().value(measured.traits().getFirst()), 1e-9);
  }

  @Test
  void aScoreNeedsItsMeasure() {
    Task task = Tasks.named("pole");
    assertTrue(message(task, "score", "Way: 1").startsWith("score: there is no measure \"Way\""));
    assertTrue(message(task, "measures", "A = average (tail)").startsWith("measures: the robot has no sensor"));
    assertTrue(message(task, "measures", "A = average (*)", "factors", "A: 2").startsWith("factors must"));
    assertTrue(message(task, "measures", "A = average (*)", "score", "A: much").startsWith("score:"));
  }

  private static String message(Task task, String... settings) {
    return assertThrows(IllegalArgumentException.class, () -> task.create(pole(settings))).getMessage();
  }

  @Test
  void theOldSettingsForWalkingKeepTheirMeaning() {
    Task yars = Tasks.named("yars");
    assertSame(Walking.TRAITS, yars.traits(new Values(yars.parameters(), java.util.Map.of("forward", "y"))));
    assertEquals(List.of(), yars.traits(new Values(yars.parameters(), java.util.Map.of())));
  }
}
