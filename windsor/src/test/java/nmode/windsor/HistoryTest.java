package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.wallingford.RunFolder.Entry;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class HistoryTest {
  private static History of(int generations, int size) {
    var history = new History();
    for (int g = 1; g <= generations; g++) {
      history.add(Lab.generation(g, size));
    }
    return history;
  }

  @Test
  void shortRunsAreKeptCompletely() {
    History history = of(100, 30);
    assertEquals(100, history.slices().size());
    assertEquals(3000, history.slices().stream().mapToInt(s -> s.everyone().size()).sum());
    assertEquals(100, history.best(History.Measure.FITNESS, 400).x().length);
  }

  @Test
  void longRunsAreThinnedEvenly() {
    History history = of(10_000, 100);
    List<History.Slice> slices = history.slices();
    assertTrue(slices.size() <= History.MAX_SLICES && slices.size() > History.MAX_SLICES / 4, "" + slices.size());
    assertEquals(1, slices.getFirst().generation());
    assertEquals(10_000, slices.getLast().generation());
    int stride = slices.get(1).generation() - 1;
    for (int i = 0; i < slices.size() - 1; i++) {
      assertEquals(1 + i * stride, slices.get(i).generation());
    }
    assertTrue(slices.stream().mapToInt(s -> s.everyone().size()).sum() <= History.MAX_DOTS);
    assertEquals(10_000, history.generations());
  }

  @Test
  void hugeGenerationsKeepTheBest() {
    var history = new History();
    for (int g = 1; g <= 200; g++) {
      history.add(Lab.generation(g, 5000));
      History.Slice last = history.slices().getLast();
      assertEquals(g, last.generation());
      assertTrue(last.everyone().size() <= History.MAX_PER_SLICE);
      assertEquals(5000, last.everyone().getFirst().fitness());
    }
    assertTrue(history.slices().stream().mapToInt(s -> s.everyone().size()).sum() <= History.MAX_DOTS);
  }

  @Test
  void ancestorsAreFoundAfterThinning() {
    History history = of(5000, 20);
    Entry last = history.slices().getLast().everyone().get(7);
    List<History.Point> way = history.ancestors(last);
    assertEquals(history.slices().size(), way.size());
    for (History.Point p : way) {
      assertEquals(7, p.entry().id() % 20);
    }
    assertEquals(1, way.getLast().entry().generation());
  }

  @Test
  void ancestorsOfSomeoneWhoLivesOn() {
    var history = new History();
    var first = new Entry(1, 1, 0, 1, 5, 5, 1, 0, 0);
    history.add(List.of(new Entry(1, 0, -1, 0, 4, 4, 1, 0, 0), first));
    history.add(List.of(new Entry(2, 1, 0, 1, 6, 6, 1, 0, 0), new Entry(2, 2, 1, 2, 3, 3, 0, 0, 0)));
    history.add(List.of(new Entry(3, 1, 0, 1, 7, 7, 1, 0, 0), new Entry(3, 3, 1, 3, 8, 8, 0, 0, 0)));
    assertEquals(List.of(first), history.ancestors(first).stream().map(History.Point::entry).toList());
    List<History.Point> way = history.ancestors(history.slices().getLast().everyone().getFirst());
    assertEquals(List.of(7.0, 6.0, 5.0), way.stream().map(p -> p.entry().fitness()).toList());
    way = history.ancestors(history.slices().getLast().everyone().get(1));
    assertEquals(List.of(3L, 1L, 1L), way.stream().map(p -> p.entry().id()).toList());
    assertEquals(List.of(true, true, false), way.stream().map(History.Point::firstOfAncestor).toList());
  }

  @Test
  void thinnedCurveKeepsPeaksAndTheEnd() {
    var history = new History();
    for (int g = 1; g <= 9999; g++) {
      double fitness = g == 4321 ? 1000 : g % 2;
      history.add(List.of(new Entry(g, g, g - 1, g, fitness, fitness, 1, 0, 0)));
    }
    History.Curve best = history.best(History.Measure.FITNESS, 300);
    assertEquals(300, best.x().length);
    assertEquals(9999, best.x()[299]);
    assertEquals(1000, Arrays.stream(best.y()).max().orElseThrow());
    assertEquals(1, Arrays.stream(best.y()).min().orElseThrow());
    History.Curve mean = history.mean(History.Measure.FITNESS, 300);
    assertEquals(0.5, mean.y()[0], 0.02);
    assertEquals(1000, history.high(History.Measure.FITNESS));
    assertEquals(0, history.low(History.Measure.FITNESS));
  }

  @Test
  void invalidFitnessDoesNotSpoilTheMean() {
    var history = new History();
    history.add(
        List.of(
            new Entry(1, 0, -1, 0, 4, 4, 1, 2, 0), new Entry(1, 1, 0, 1, Double.NaN, Double.NaN, 0, 9, 0),
            new Entry(1, 2, 0, 1, 8, 8, 0, 4, 0)));
    assertEquals(6, history.mean(History.Measure.FITNESS, 10).y()[0]);
    assertEquals(3, history.mean(History.Measure.NEURONS, 10).y()[0]);
    assertEquals(8, history.best(History.Measure.FITNESS, 10).y()[0]);
    assertEquals(8, history.high(History.Measure.FITNESS));
    history.add(List.of(new Entry(2, 1, 0, 1, Double.NaN, Double.NaN, 1, 9, 0)));
    assertEquals(1, history.mean(History.Measure.FITNESS, 10).x().length);
  }

  @Test
  void familyTreeShowsBothParents() {
    var history = new History();
    history.add(List.of(new Entry(1, 0, -1, 0, 4, 4, 2, 1, 0), child(1, 1, 0, -1, 1, 1), child(1, 2, 0, -1, 1, 1)));
    history.add(List.of(child(2, 1, 0, -1, 1, 1), child(2, 2, 0, -1, 1, 0), child(2, 3, 1, 2, 2, 1), child(2, 4, 2, -1, 2, 0)));
    History.Family family = history.family(history.slices().getLast().everyone());
    assertEquals(List.of(0L, 1L, 2L, 3L), family.everyone().stream().map(History.Relative::id).sorted().toList());
    assertEquals(1, family.crossovers());
    History.Relative both = family.everyone().stream().filter(r -> r.id() == 3).findFirst().orElseThrow();
    assertEquals(1, family.everyone().get(both.parentRow()).id());
    History.Relative second = family.everyone().get(both.mateRow());
    assertEquals(2, second.id());
    assertEquals(2, second.last(), "its line goes on to the child");
    assertEquals(2, family.linesBefore(1));
    assertEquals(1, family.linesBefore(10));
  }

  private static Entry child(int generation, long id, long parent, long mate, int born, int offspring) {
    return new Entry(generation, id, parent, born, 1, 1, offspring, 1, 0, mate, 0, List.of());
  }

  @Test
  void generationsMustFollowEachOther() {
    History history = of(3, 2);
    assertThrows(IllegalArgumentException.class, () -> history.add(Lab.generation(5, 2)));
  }
}
