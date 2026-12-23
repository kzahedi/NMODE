package nmode.reading;

import nmode.cholsey.Genome;

/**
 * One entry of an evolution file of the original ISEE. For each generation and population the file has the best
 * individuals and then the oldest one, which may be one of the best again.
 *
 * @param populationIndex number of the population in its generation
 * @param index number of the entry in its population
 * @param outputPerformance the fitness; may be NaN
 * @param systemPerformance the fitness minus the costs for neurons and synapses; may be NaN
 * @param age how many generations it has survived
 * @param pin its number in the population, or -1 if the file does not give it
 * @param parentPin the number of its parent, or -1 if it has none or the file does not give it
 */
public record Individual(
    int generation,
    String population,
    int populationIndex,
    int index,
    double outputPerformance,
    double systemPerformance,
    int age,
    int pin,
    int parentPin,
    Genome genome) {}
