package nmode.wallingford;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;
import java.util.List;

/**
 * A network in the evolution.
 *
 * @param id counted through the whole run
 * @param parent id of the parent, -1 for the first one
 * @param mate id of the second parent, or -1
 * @param born the generation in which it was made
 * @param origin the generation in which its line began. A newcomer starts one, and so does a child with a design from
 *     another parent, because its parts have to get used to each other
 * @param traits how it moved, from 0 to 1, on average; empty if the task has none
 * @param modules what the genome was put together from, or null for a network in one piece
 * @param fitness average over the trials of the latest generation; not a number if the simulator gave none
 * @param afterCosts fitness less the costs of its neurons and synapses; decides on the offspring
 * @param offspring how many it gets in the next generation; with 0 it is gone
 */
public record Individual(
    long id, long parent, long mate, int born, int origin, Genome genome, Modules modules, double fitness, double afterCosts,
    List<Double> traits, int offspring) {

  static Individual child(long id, long parent, long mate, int born, int origin, Body body) {
    return new Individual(
        id, parent, mate, born, origin, body.genome(), body.modules(), Double.NaN, Double.NaN, List.of(), 0);
  }

  Body body() {
    return new Body(genome, modules);
  }

  public int hidden() {
    return genome.count(NeuronType.HIDDEN);
  }

  Individual evaluated(double newFitness, double newAfterCosts, List<Double> newTraits) {
    return new Individual(id, parent, mate, born, origin, genome, modules, newFitness, newAfterCosts, newTraits, 0);
  }

  Individual withOffspring(int number) {
    return new Individual(id, parent, mate, born, origin, genome, modules, fitness, afterCosts, traits, number);
  }

  /** For sorting: an invalid fitness counts as the worst. */
  double rank() {
    return Double.isFinite(afterCosts) ? afterCosts : Double.NEGATIVE_INFINITY;
  }
}
