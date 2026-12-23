/** The neural network: genome, network and learning rules. */
module nmode.cholsey {
  exports nmode.cholsey;

  uses nmode.cholsey.LearningRule;
  provides nmode.cholsey.LearningRule with nmode.cholsey.EmptyRule;
}
