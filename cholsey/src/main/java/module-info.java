/** The neural network: genome, network and learning rules. */
module isee.cholsey {
  exports isee.cholsey;

  uses isee.cholsey.LearningRule;
  provides isee.cholsey.LearningRule with isee.cholsey.EmptyRule;
}
