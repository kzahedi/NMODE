package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.donnington.Spec;

/**
 * Everything the window shows of a running network at one moment. Never changes.
 *
 * @param genome with all changes made by hand
 * @param spec of the simulator, or null if there is none
 * @param sensors in the units of the simulator
 * @param motors what the network asked for in the last step
 * @param outputs of all neurons
 * @param weights the present weights if they can change by themselves, otherwise null
 * @param pole or null if the task is another one
 * @param problem why it cannot run, or empty
 */
record Frame(
    Genome genome,
    Spec spec,
    long seed,
    boolean playing,
    int steps,
    double fitness,
    boolean finished,
    double[] sensors,
    double[] motors,
    double[] outputs,
    double[] weights,
    PoleState pole,
    String problem) {}
