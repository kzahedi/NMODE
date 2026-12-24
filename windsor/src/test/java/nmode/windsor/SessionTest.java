package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.donnington.Task;
import nmode.donnington.Tasks;
import nmode.windsor.RunController.State;
import nmode.wallingford.RunFolder.Entry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The whole program without its views. One thread stands in for that of the window. */
class SessionTest {
  @TempDir Path temp;

  private final Lab lab = new Lab();
  private final ExecutorService window = Executors.newSingleThreadExecutor();
  private Session session;

  private Task task(String name) {
    return name.equals("lab") ? lab : Tasks.named(name);
  }

  @BeforeEach
  void start() {
    session = in(() -> new Session(temp, 2, this::task, window));
  }

  @AfterEach
  void close() throws InterruptedException {
    session.close();
    window.shutdown();
    assertTrue(window.awaitTermination(10, TimeUnit.SECONDS));
    // A trial that was going on ends a little later.
    Lab.until("all simulators are closed", () -> lab.open.get() == 0);
  }

  private <T> T in(Supplier<T> action) {
    return CompletableFuture.supplyAsync(action, window).orTimeout(20, TimeUnit.SECONDS).join();
  }

  private void does(Runnable action) {
    in(
        () -> {
          action.run();
          return null;
        });
  }

  private void until(String what, Supplier<Boolean> condition) throws InterruptedException {
    Lab.until(what, () -> in(condition));
  }

  private void evolve(String name, int generations) throws InterruptedException {
    does(
        () ->
            session.create(
                temp.resolve(name), lab.config(Map.of()), generations, why -> session.say(why)));
    until(
        name + " is there",
        () ->
            session.run() != null && session.run().path().endsWith(name) && session.run().state() == State.PAUSED
                && session.pick.get() != null
                && session.pick.get().item() == session.item.get()
                && session.pick.get().entry().generation() == generations);
  }

  @Test
  void evolvesAndOpensTheBestInRunWithTheSameFitness() throws Exception {
    evolve("run-1", 5);
    assertFalse(session.setup.get());
    Entry best = in(() -> session.pick.get().entry());
    assertEquals(History.fittest(session.run().latest()), best);
    does(() -> session.openPick(Session.Mode.RUN));
    until("Run has it", () -> session.subject.get() != null);
    assertEquals("Individual " + best.id(), session.subject.get().name());
    session.player.speed(100);
    session.player.play();
    until("the trial ends", () -> session.player.frame() != null && session.player.frame().finished());
    assertEquals(best.fitness(), session.player.frame().fitness());
  }

  @Test
  void selectedIndividualStaysWhileTheEvolutionGoesOn() throws Exception {
    evolve("run-1", 3);
    Entry someone = in(() -> session.run().history().slices().getFirst().everyone().getLast());
    does(() -> session.pick(someone));
    does(() -> session.run().start(6, 2));
    until("it goes on", () -> session.run().history().generations() == 6 && session.run().state() == State.PAUSED);
    Thread.sleep(250);
    assertEquals(someone, in(() -> session.pick.get().entry()));
    does(() -> session.follow.set(true));
    assertEquals(6, in(() -> session.pick.get().entry().generation()));
    until("its network is there", () -> session.picked.get() != null);
  }

  @Test
  void newestRunIsFirstWhateverItsName() throws Exception {
    var start = java.time.Instant.parse("2026-12-01T10:00:00Z");
    for (String name : List.of("b", "c", "a")) {
      evolve(name, 1);
      start = start.plusSeconds(60);
      Files.setAttribute(temp.resolve(name), "creationTime", java.nio.file.attribute.FileTime.from(start));
    }
    session.close();
    session = in(() -> new Session(temp, 2, this::task, window));
    does(session::findRuns);
    until("one is open", () -> session.run() != null);
    assertEquals(List.of("a", "c", "b"), names());
    assertEquals("a", session.item.get().path.getFileName().toString());
    evolve("d", 1);
    assertEquals(List.of("d", "a", "c", "b"), names());
  }

  private List<String> names() throws Exception {
    return in(() -> session.items.stream().map(i -> i.path.getFileName().toString()).toList());
  }

  @Test
  void findsRunsAndResumesThem() throws Exception {
    evolve("run-2", 2);
    evolve("run-10", 3);
    Files.createDirectory(temp.resolve("something else"));
    Files.createDirectory(temp.resolve("broken"));
    Files.writeString(temp.resolve("broken/config.json"), "{");
    session.close();
    session = in(() -> new Session(temp, 2, this::task, window));
    does(session::findRuns);
    until("the newest one is open", () -> session.run() != null && session.pick.get() != null);
    assertEquals(2, session.items.size());
    assertEquals("Run 10", session.item.get().name);
    assertEquals(2, session.items.getLast().generation());
    assertNull(session.items.getLast().run);
    assertEquals(temp.resolve("run-11"), RunItem.next(temp));
    does(() -> session.run().start(4, 2));
    until("it goes on", () -> session.run().history().generations() == 4);
  }

  @Test
  void problemsBecomeMessages() throws Exception {
    does(() -> session.openRun(temp.resolve("nothing")));
    until("a message comes", () -> session.message.get().contains("holds no run"));
    var why = new AtomicReference<String>();
    does(() -> session.create(temp.resolve("x"), lab.config(Map.of("start", "0.13")), 5, why::set));
    until("it fails", () -> why.get() != null);
    assertEquals("start must not be 0.13", why.get());
    assertFalse(session.starting.get());
    Files.writeString(temp.resolve("bad.json"), "{}");
    does(() -> session.openNetwork(temp.resolve("bad.json")));
    until("a message comes", () -> !session.message.get().contains("holds no run"));
    assertNull(session.subject.get());
    evolve("run-1", 1); // Still usable.
  }

  @Test
  void openedNetworkFindsItsTaskAndStaysInRun() throws Exception {
    evolve("run-1", 2);
    Path file = temp.resolve("saved.json");
    does(() -> session.openPick(Session.Mode.RUN));
    until("Run has it", () -> session.subject.get() != null);
    does(
        () -> {
          session.edits().bias(0, 0.75);
          session.save(file);
        });
    until("it is saved", () -> session.message.get().equals("Saved saved.json"));
    assertEquals(0.75, NetworkFiles.read(file).neurons().getFirst().bias());
    does(() -> session.openNetwork(file));
    until("it is open", () -> session.subject.get().name().equals("saved.json"));
    assertEquals("lab", session.subject.get().task().name());
    does(() -> session.mode.set(Session.Mode.EVOLVE));
    does(() -> session.run().start(4, 2));
    until("the best is a new one", () -> session.pick.get().entry().generation() == 4);
    does(() -> session.mode.set(Session.Mode.RUN));
    Thread.sleep(100);
    assertEquals("saved.json", in(() -> session.subject.get().name()));
    does(() -> session.openPick(Session.Mode.RUN));
    until("the individual is back", () -> session.subject.get().name().startsWith("Individual"));
  }

  @Test
  void networkFileFindsAPoleWithTheRightNumberOfSensors() throws Exception {
    var two =
        nmode.cholsey.Genome.of(
            nmode.cholsey.Transfer.TANH,
            java.util.stream.IntStream.range(0, 7)
                .mapToObj(
                    i ->
                        nmode.cholsey.NeuronGene.of(
                            i < 6 ? nmode.cholsey.NeuronType.INPUT : nmode.cholsey.NeuronType.OUTPUT))
                .toList(),
            java.util.List.of());
    NetworkFiles.write(two, temp.resolve("two.json"));
    does(() -> session.openNetwork(temp.resolve("two.json")));
    until("it is open", () -> session.subject.get() != null && session.player.frame() != null);
    assertEquals("2", session.subject.get().settings().text("segments"));
    assertNotNull(session.player.frame().pole());
  }

  @Test
  void changesToANetworkAreRemembered() throws Exception {
    evolve("run-1", 2);
    does(() -> session.openPick(Session.Mode.RUN));
    until("Run has it", () -> session.subject.get() != null);
    Subject first = session.subject.get();
    does(() -> session.edits().bias(0, 0.5));
    does(() -> session.show(new Subject("other", "", EditsTest.SMALL, lab, first.settings(), true, 1, "1")));
    assertEquals(0, session.edits().count());
    does(() -> session.show(first));
    assertEquals(1, session.edits().count());
    session.player.settle();
    assertEquals(0.5, session.player.frame().genome().neurons().getFirst().bias());
  }

  @Test
  void closingWhileARunIsBusyKeepsTheCheckpoint() throws Exception {
    lab.slow = 1;
    does(() -> session.create(temp.resolve("run-1"), lab.config(Map.of()), 1000, why -> session.say(why)));
    until("it runs", () -> session.run() != null && session.run().history().generations() >= 1);
    session.close();
    int last = session.run().history().generations();
    assertEquals(State.STOPPED, session.run().state());
    try (RunController again = RunController.open(temp.resolve("run-1"), this::task)) {
      assertEquals(last, again.history().generations());
    }
  }
}
