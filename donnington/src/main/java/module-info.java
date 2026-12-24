/** Runs a network in a simulator: the interface to simulators, the built-in tasks and YARS. */
module nmode.donnington {
  requires transitive nmode.cholsey;
  // For experiments, which are compiled when they are needed.
  requires java.compiler;
  requires jdk.compiler;

  exports nmode.donnington;
}
