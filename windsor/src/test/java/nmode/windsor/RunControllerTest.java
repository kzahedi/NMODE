package nmode.windsor;

import static nmode.windsor.Lab.until;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.wallingford.Evolution;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder;
import nmode.windsor.RunController.State;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunControllerTest {
  private static final List<String> FILES =
      List.of("config.json", "generations.csv", "individuals.csv", "networks.jsonl", "best.json", "checkpoint.json");

  @TempDir Path temp;
  private final Lab lab = new Lab();

  private RunController create(String name) throws IOException {
    return RunController.create(temp.resolve(name), lab.config(Map.of()), n -> lab, 2);
  }

  private RunController open(String name) throws IOException {
    return RunController.open(temp.resolve(name), n -> lab);
  }

  private static void runTo(RunController run, int generation) throws InterruptedException {
    run.start(generation, 2);
    until("generation " + generation, () -> run.state() == State.PAUSED);
    assertEquals(generation, run.history().generations());
  }

  /** What the command line would write. */
  private Path expected(RunConfig config, int generations) throws Exception {
    RunFolder folder = RunFolder.create(temp.resolve("expected"), config, n -> lab);
    try (var evolution = new Evolution(config, 1)) {
      for (int i = 0; i < generations; i++) {
        folder.append(evolution.next(), evolution);
      }
    }
    return folder.path();
  }

  private static void assertSameFiles(Path expected, Path actual) throws IOException {
    for (String file : FILES) {
      assertArrayEquals(Files.readAllBytes(expected.resolve(file)), Files.readAllBytes(actual.resolve(file)), file);
    }
  }

  @Test
  void runInUseIsRefusedAndLaterGoesOnWhereTheOtherOneStopped() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 3);
      try (RunController other = open("run")) {
        runTo(run, 5);
        other.start(9, 1);
        until("it is refused", () -> other.state() == State.FAILED);
        assertTrue(other.problem().contains("in use"), other.problem());
        assertEquals(3, other.history().generations());
        run.stop();
        until("it stops", () -> run.state() == State.STOPPED);
        runTo(other, 9);
        assertEquals(9, other.latest().getFirst().generation());
      }
    }
    assertSameFiles(expected(lab.config(Map.of()), 9), temp.resolve("run"));
  }

  @Test
  void pausesStopsAndResumesWithTheSameFilesAsTheCommandLine() throws Exception {
    try (RunController run = create("run")) {
      assertEquals(State.STOPPED, run.state());
      runTo(run, 4);
      runTo(run, 7); // Goes on in memory.
      run.stop();
      until("it stops", () -> run.state() == State.STOPPED);
      runTo(run, 9); // Goes on from the folder.
    }
    try (RunController again = open("run")) {
      assertEquals(9, again.history().generations());
      assertEquals(9, again.latest().getFirst().generation());
      runTo(again, 12);
    }
    assertSameFiles(expected(lab.config(Map.of()), 12), temp.resolve("run"));
    assertEquals(0, lab.open.get());
  }

  @Test
  void openedRunShowsTheSameAsTheRunningOne() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 6);
      try (RunController opened = open("run")) {
        assertEquals(run.latest(), opened.latest());
        assertEquals(run.history().slices(), opened.history().slices());
        for (var entry : run.latest()) {
          assertEquals(run.genome(entry.id()), opened.genome(entry.id()));
        }
      }
    }
  }

  @Test
  void followsARunThatAnotherProgramEvolves() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 2);
      try (RunController watching = open("run")) {
        var news = new java.util.concurrent.atomic.AtomicInteger();
        watching.onChange(news::incrementAndGet);
        runTo(run, 5);
        watching.look();
        assertTrue(watching.elsewhere());
        assertEquals(1, news.get());
        assertEquals(run.latest(), watching.latest());
        assertEquals(run.history().slices(), watching.history().slices());
        watching.look();
        assertEquals(1, news.get(), "nothing new");

        watching.start(9, 1);
        until("the run in use is refused", () -> watching.state() == State.FAILED);
        watching.look();
        assertEquals(State.STOPPED, watching.state(), "in use is no problem");
        runTo(run, 6); // The look must not take the lock away.
        run.stop(); // Gives the lock back.
        until("it stops", () -> run.state() == State.STOPPED);
        watching.look();
        assertFalse(watching.elsewhere());
        assertEquals(6, watching.history().generations());
        runTo(watching, 9);
      }
    }
    assertSameFiles(expected(lab.config(Map.of()), 9), temp.resolve("run"));
  }

  @Test
  void pausesAfterThePresentGeneration() throws Exception {
    lab.slow = 1;
    try (RunController run = create("run")) {
      run.start(1000, 2);
      until("it runs", () -> run.history().generations() >= 1);
      run.pause();
      assertTrue(run.state() == State.PAUSING || run.state() == State.PAUSED);
      until("it pauses", () -> run.state() == State.PAUSED);
      int now = run.history().generations();
      Thread.sleep(100);
      assertEquals(now, run.history().generations());
      lab.slow = 0;
      runTo(run, now + 2);
    }
  }

  @Test
  void changedSettingsAreAppliedAndWritten() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 3);
      run.change(run.settings().with("populationSize", "60"));
      assertEquals("60", run.settings().text("populationSize"));
      runTo(run, 5);
      assertTrue(run.latest().size() > 40, "" + run.latest().size());
      assertEquals(4, run.config().changes().getFirst().fromGeneration());
      run.change(run.settings()); // The same again is no change.
      runTo(run, 6);
      assertEquals(1, run.config().changes().size());
    }
    assertEquals("60", open("run").settings().text("populationSize"));
  }

  @Test
  void settingsOfTheTaskCanChangeAsWell() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 2);
      run.changeTask(run.taskSettings().with("steps", "7"));
      assertEquals("7", run.taskSettings().text("steps"));
      runTo(run, 4);
      assertEquals("20", run.config().taskAt(2).text("steps"));
      assertEquals("7", run.config().taskAt(3).text("steps"));
      run.change(run.settings().with("populationSize", "60"));
      runTo(run, 5);
      assertEquals("7", run.config().taskAt(5).text("steps"));
    }
    try (RunController again = open("run")) {
      assertEquals("7", again.taskSettings().text("steps"));
      assertEquals("20", again.config().taskSettings().text("steps"));
      runTo(again, 6);
    }
  }

  @Test
  void changeWhileStoppedCountsWhenItGoesOn() throws Exception {
    create("run").close();
    try (RunController run = open("run")) {
      run.change(run.settings().with("populationSize", "60"));
      runTo(run, 2);
      assertEquals(1, run.config().changes().getFirst().fromGeneration());
      assertTrue(run.latest().size() > 40);
    }
  }

  @Test
  void brokenSimulatorIsReportedAndCanBeRepaired() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 3);
      lab.broken = true;
      run.start(10, 2);
      until("it fails", () -> run.state() == State.FAILED);
      assertTrue(run.problem().contains("The simulator crashed"), run.problem());
      assertEquals(3, run.history().generations());
      lab.broken = false;
      runTo(run, 5);
      assertEquals("", run.problem());
    }
    assertSameFiles(expected(lab.config(Map.of()), 5), temp.resolve("run"));
    assertEquals(0, lab.open.get());
  }

  @Test
  void fullDiskIsReportedAndTheRunGoesOnLater() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 3);
      // Nothing can be written beside the checkpoint, as if the disk were full in the middle of a generation.
      Path obstacle = Files.createDirectory(temp.resolve("run/checkpoint.json.new"));
      run.start(10, 2);
      until("it fails", () -> run.state() == State.FAILED);
      assertFalse(run.problem().isBlank());
      assertEquals(3, run.history().generations());
      try (RunController seen = open("run")) {
        assertEquals(3, seen.history().generations());
      }
      Files.delete(obstacle);
      runTo(run, 6);
    }
    assertSameFiles(expected(lab.config(Map.of()), 6), temp.resolve("run"));
  }

  @Test
  void closingInTheMiddleOfAGenerationKeepsTheLastCheckpoint() throws Exception {
    lab.slow = 2;
    RunController run = create("run");
    run.start(1000, 2);
    until("it runs", () -> run.history().generations() >= 2);
    Thread.sleep(30);
    long start = System.nanoTime();
    run.close();
    assertTrue(System.nanoTime() - start < 5e9);
    assertEquals(State.STOPPED, run.state());
    int last = run.history().generations();
    run.start(1000, 2);
    assertEquals(State.STOPPED, run.state());
    lab.slow = 0;
    assertSameFiles(expected(lab.config(Map.of()), last), temp.resolve("run"));
    try (RunController again = open("run")) {
      assertEquals(last, again.history().generations());
      runTo(again, last + 1);
    }
  }

  @Test
  void closingAPausedRunOrOneThatNeverStarted() throws Exception {
    create("never").close();
    RunController run = create("run");
    runTo(run, 1);
    run.close();
    assertEquals(State.STOPPED, run.state());
    assertEquals(0, lab.open.get());
  }

  @Test
  void wrongSettingLeavesNoFolder() {
    var e =
        assertThrows(
            IllegalArgumentException.class,
            () -> RunController.create(temp.resolve("run"), lab.config(Map.of("start", "0.13")), n -> lab, 1));
    assertTrue(e.getMessage().startsWith("start "));
    assertFalse(Files.exists(temp.resolve("run")));
  }

  @Test
  void neverOverwritesARun() throws Exception {
    create("run").close();
    assertThrows(IOException.class, () -> create("run"));
    assertEquals(0, lab.open.get());
  }

  @Test
  void damagedFolderIsAProblemAndNoCrash() throws Exception {
    try (RunController run = create("run")) {
      runTo(run, 2);
    }
    Files.writeString(temp.resolve("run/individuals.csv"), "generation\n1,x,y\n");
    var e = assertThrows(IOException.class, () -> open("run"));
    assertTrue(e.getMessage().contains("individuals.csv is damaged"), e.getMessage());
    assertThrows(IOException.class, () -> open("nothing"));
  }

  @Test
  void everyChangeIsAnnounced() throws Exception {
    var calls = new AtomicInteger();
    try (RunController run = create("run")) {
      run.onChange(calls::incrementAndGet);
      runTo(run, 5);
      assertTrue(calls.get() >= 6);
    }
  }
}
