package nmode.wallingford;

import nmode.cholsey.Genome;

/**
 * The controller of an individual.
 *
 * @param genome the whole network
 * @param modules what it was put together from, or null for a network in one piece
 */
record Body(Genome genome, Modules modules) {
  static Body of(ModulePlan plan, Modules modules) {
    return new Body(modules.whole(plan), modules);
  }
}
