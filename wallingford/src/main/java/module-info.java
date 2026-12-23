/** The evolution: mutation, selection, evaluation on all cores, run folders. */
module isee.wallingford {
  requires transitive isee.cholsey;
  requires transitive isee.donnington;
  requires isee.reading;
  requires com.fasterxml.jackson.databind;

  exports isee.wallingford;
}
