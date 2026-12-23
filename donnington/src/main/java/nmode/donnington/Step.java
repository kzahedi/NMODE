package nmode.donnington;

/**
 * What a simulator answers to one step.
 *
 * @param sensors in the units of the simulator
 * @param reward added up to the fitness
 * @param finished after a failure or when the time is over
 */
public record Step(double[] sensors, double reward, boolean finished) {}
