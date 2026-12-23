package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.cholsey.Genome;
import nmode.windsor.Plan.Span;
import nmode.windsor.Variable.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The test thread plays the thread of the window. */
class AnalysisTest {
  private static final Variable BIAS = new Variable(Kind.BIAS, 1);

  private final LinkedBlockingQueue<Runnable> window = new LinkedBlockingQueue<>();
  private final Analysis analysis = new Analysis(2, window::add);

  @AfterEach
  void close() {
    analysis.close();
  }

  private void until(BooleanSupplier done) throws InterruptedException {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (!done.getAsBoolean()) {
      assertTrue(System.nanoTime() < end, "took too long: " + analysis.problem.get());
      Runnable next = window.poll(20, TimeUnit.MILLISECONDS);
      if (next != null) {
        next.run();
      }
    }
  }

  private void open(Genome genome, Tool tool) throws InterruptedException {
    analysis.tool.set(tool);
    analysis.open(genome, genome);
    until(analysis::finished);
  }

  @Test
  void mapComesRoughFirstThenComplete() throws InterruptedException {
    var seen = new ArrayList<Boolean>();
    analysis.outcome.addListener((o, a, b) -> seen.add(b.coarse()));
    open(Nets.chaos(), Tool.PERIODS);
    assertEquals(List.of(true, false), seen);
  }

  @Test
  void zoomGoesInAndBack() throws InterruptedException {
    open(Nets.chaos(), Tool.PERIODS);
    Plan all = analysis.plan.get();
    analysis.zoom(new Span(1, 2), null);
    analysis.zoom(null, new Span(-10, -5));
    until(analysis::finished);
    assertEquals(new Span(1, 2), analysis.plan.get().rangeX());
    assertEquals(new Span(-10, -5), analysis.plan.get().rangeY());
    analysis.back();
    assertTrue(analysis.zoomed.get());
    analysis.back();
    assertFalse(analysis.zoomed.get());
    until(analysis::finished);
    assertEquals(all, analysis.plan.get());
  }

  @Test
  void zoomOfTheOutputsNeedsNoNewCalculation() throws InterruptedException {
    open(Nets.chaos(), Tool.BIFURCATION);
    Object data = analysis.outcome.get().data();
    analysis.zoom(null, new Span(0.2, 0.4));
    assertTrue(analysis.finished());
    assertSame(data, analysis.outcome.get().data());
    assertEquals(new Span(0.2, 0.4), analysis.plan.get().viewY());
  }

  @Test
  void changedNetworkKeepsTheSettingsAndTheWayBack() throws InterruptedException {
    Genome chaos = Nets.chaos();
    open(chaos, Tool.BIFURCATION);
    Plan all = analysis.plan.get();
    analysis.zoom(new Span(1, 2), null);
    Genome changed = BIAS.in(chaos, 1.5);
    analysis.open(changed, chaos);
    until(analysis::finished);
    assertEquals(new Span(1, 2), analysis.plan.get().rangeX());
    assertEquals(changed, analysis.outcome.get().plan().genome());
    analysis.back();
    assertEquals(all.with(changed), analysis.plan.get());

    analysis.open(Nets.memory(), Nets.memory());
    assertNull(analysis.plan.get());
    assertNull(analysis.outcome.get());
    until(analysis::finished);
  }

  @Test
  void toolsThatBelongTogetherShareSettingsAndResults() throws InterruptedException {
    open(Nets.memory(), Tool.BASINS);
    Object data = analysis.outcome.get().data();
    analysis.tool.set(Tool.SETTLING);
    assertTrue(analysis.finished());
    assertSame(data, analysis.outcome.get().data());

    analysis.tool.set(Tool.BIFURCATION);
    until(analysis::finished);
    Variable input = new Variable(Kind.WEIGHT, 1);
    analysis.vary(input, null);
    analysis.tool.set(Tool.LIAPUNOV);
    assertEquals(input, analysis.plan.get().x());
  }

  @Test
  void exponentsOfALargeNetworkStayAffordableAfterABifurcation() throws InterruptedException {
    open(Nets.random(5, 5, 95, 2000, 1, 1), Tool.BIFURCATION);
    analysis.tool.set(Tool.LIAPUNOV);
    assertTrue(Suggest.cost(analysis.plan.get()) < 3e10);
  }

  @Test
  void afterCancelTheOldPictureIsNotTheResult() throws InterruptedException {
    open(Nets.chaos(), Tool.BIFURCATION);
    analysis.change(analysis.plan.get().with("warmUp", 100_000).with("points", 4000));
    analysis.cancel();
    assertFalse(analysis.calculator().busy().get());
    assertNotNull(analysis.outcome.get());
    assertFalse(analysis.finished());
    analysis.change(analysis.plan.get().with("warmUp", 10).with("points", 100));
    until(analysis::finished);
    analysis.cancel();
    analysis.again();
    until(analysis::finished);
  }

  @Test
  void aNewCalculationEndsTheOldOneAndHidesItsResult() throws InterruptedException {
    Calculator calculator = analysis.calculator();
    var started = new CountDownLatch(1);
    var cancelled = new CountDownLatch(1);
    var wrong = new AtomicBoolean();
    calculator.start(
        (monitor, show) -> {
          show.accept(() -> wrong.set(true));
          started.countDown();
          while (!monitor.cancelled()) {
            Thread.onSpinWait();
          }
          cancelled.countDown();
          show.accept(() -> wrong.set(true));
        },
        why -> wrong.set(true));
    assertTrue(started.await(5, TimeUnit.SECONDS));
    var right = new AtomicBoolean();
    calculator.start((monitor, show) -> show.accept(() -> right.set(true)), why -> wrong.set(true));
    assertTrue(cancelled.await(5, TimeUnit.SECONDS));
    until(() -> right.get() && !calculator.busy().get());
    assertFalse(wrong.get());
  }

  @Test
  void failureIsReportedOnceAndTheNextOneWorks() throws InterruptedException {
    var problems = new ArrayList<String>();
    analysis.calculator().start(
        (monitor, show) -> {
          throw new IllegalArgumentException("Not like this");
        },
        problems::add);
    until(() -> !problems.isEmpty());
    assertEquals(List.of("Not like this"), problems);
    open(Nets.memory(), Tool.RETURN_MAP);
  }

  @Test
  void closingDuringACalculationIsQuick() throws InterruptedException {
    open(Nets.chaos(), Tool.LIAPUNOV);
    analysis.change(analysis.plan.get().with("steps", 100_000).with("points", 4000));
    Thread.sleep(50);
    long start = System.nanoTime();
    analysis.close();
    assertTrue(System.nanoTime() - start < 1_500_000_000L);
  }
}
