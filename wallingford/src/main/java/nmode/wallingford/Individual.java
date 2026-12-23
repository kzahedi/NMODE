package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;

/**
 * A network in the evolution.
 *
 * @param id counted through the whole run
 * @param parent id of the parent, -1 for the first one
 * @param born the generation in which it was made
 * @param fitness average over the trials of the latest generation; not a number if the simulator gave none
 * @param afterCosts fitness less the costs of its neurons and synapses; decides on the offspring
 * @param offspring how many it gets in the next generation; with 0 it is gone
 */
public record Individual(
    long id, long parent, int born, Genome genome, double fitness, double afterCosts, int offspring) {

  public int hidden() {
    return genome.count(NeuronType.HIDDEN);
  }

  Individual evaluated(double newFitness, double newAfterCosts) {
    return new Individual(id, parent, born, genome, newFitness, newAfterCosts, 0);
  }

  Individual withOffspring(int number) {
    return new Individual(id, parent, born, genome, fitness, afterCosts, number);
  }

  /** For sorting: an invalid fitness counts as the worst. */
  double rank() {
    return Double.isFinite(afterCosts) ? afterCosts : Double.NEGATIVE_INFINITY;
  }
}
