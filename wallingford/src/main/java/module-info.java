/** The evolution: mutation, selection, evaluation on all cores, run folders. */
module nmode.wallingford {
  requires transitive nmode.cholsey;
  requires transitive nmode.donnington;
  requires nmode.reading;
  requires com.fasterxml.jackson.databind;

  exports nmode.wallingford;
}
