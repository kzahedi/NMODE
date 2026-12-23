package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.donnington.Task;
import nmode.donnington.Values;

/**
 * A network with the task it is to be run in.
 *
 * @param name for example "Individual 4027"
 * @param origin where it comes from
 * @param seed of the first start
 * @param start says in words which start that is
 */
record Subject(
    String name,
    String origin,
    Genome genome,
    Task task,
    Values settings,
    boolean randomActivity,
    long seed,
    String start) {

  Subject in(Task newTask, Values newSettings) {
    return new Subject(name, origin, genome, newTask, newSettings, randomActivity, seed, start);
  }
}
