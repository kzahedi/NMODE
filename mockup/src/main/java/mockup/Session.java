package mockup;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** What all three modes share: the runs, the selected individual, the mode. */
final class Session {
  enum Mode {
    EVOLVE("Evolve"),
    RUN("Run"),
    ANALYSE("Analyse");

    final String label;

    Mode(String label) {
      this.label = label;
    }
  }

  /** One evolution run. Generations are calculated in the background and arrive on the window's thread. */
  static final class Run {
    private static final ExecutorService WORKER =
        Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("evolution").factory());

    final String name;
    final ObservableList<Evolution.Generation> generations = FXCollections.observableArrayList();
    final BooleanProperty playing = new SimpleBooleanProperty(false);
    Settings settings = new Settings();
    private final Evolution evolution;
    private boolean busy;

    Run(String name, long seed, int ready) {
      this.name = name;
      evolution = new Evolution(seed);
      for (int i = 0; i < ready; i++) {
        generations.add(evolution.next(settings));
      }
    }

    void step() {
      if (busy) {
        return;
      }
      busy = true;
      var used = new Settings(settings);
      WORKER.execute(
          () -> {
            Evolution.Generation next = evolution.next(used);
            Platform.runLater(
                () -> {
                  busy = false;
                  generations.add(next);
                });
          });
    }

    Evolution.Generation last() {
      return generations.getLast();
    }
  }

  final List<Run> runs = List.of(new Run("Run 12", 12, 80), new Run("Run 11", 7, 160), new Run("Run 10", 3, 60));
  final ObjectProperty<Run> run = new SimpleObjectProperty<>(runs.getFirst());
  final ObjectProperty<Evolution.Individual> selected = new SimpleObjectProperty<>();
  final ObjectProperty<Mode> mode = new SimpleObjectProperty<>(Mode.EVOLVE);
  final ReadOnlyStringWrapper message = new ReadOnlyStringWrapper("");

  Session() {
    selected.set(run.get().last().best().individual());
    run.addListener((o, a, b) -> selected.set(b.last().best().individual()));
  }

  void notInMockUp(String what) {
    message.set(what + " is not part of the mock-up.");
  }
}
