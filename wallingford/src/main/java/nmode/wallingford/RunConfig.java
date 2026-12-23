package nmode.wallingford;

import nmode.donnington.Task;
import nmode.donnington.Values;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything that decides on the result of a run. The same configuration gives the same run.
 *
 * @param changes settings changed while the run was going on, in order
 */
public record RunConfig(
    long seed, Task task, Values taskSettings, NetworkPlan network, Values evolution, List<Change> changes) {

  /**
   * New settings from this generation on.
   *
   * @param task null if those of the task stay as they were
   */
  public record Change(int fromGeneration, Values task, Values evolution) {}

  public RunConfig {
    changes = List.copyOf(changes);
  }

  public RunConfig(long seed, Task task, Values taskSettings, NetworkPlan network, Values evolution) {
    this(seed, task, taskSettings, network, evolution, List.of());
  }

  /** The settings that hold in this generation. */
  public Values evolutionAt(int generation) {
    Values now = evolution;
    for (Change change : changes) {
      if (change.fromGeneration() <= generation) {
        now = change.evolution();
      }
    }
    return now;
  }

  /** The settings of the task that hold in this generation. */
  public Values taskAt(int generation) {
    Values now = taskSettings;
    for (Change change : changes) {
      if (change.fromGeneration() <= generation && change.task() != null) {
        now = change.task();
      }
    }
    return now;
  }

  RunConfig changed(int fromGeneration, Values settings) {
    return changed(fromGeneration, taskAt(fromGeneration), settings);
  }

  RunConfig changed(int fromGeneration, Values forTask, Values settings) {
    var all = new ArrayList<>(changes);
    all.removeIf(c -> c.fromGeneration() >= fromGeneration);
    var before = new RunConfig(seed, task, taskSettings, network, evolution, all);
    all.add(new Change(fromGeneration, forTask.equals(before.taskAt(fromGeneration)) ? null : forTask, settings));
    return new RunConfig(seed, task, taskSettings, network, evolution, all);
  }
}
