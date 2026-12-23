/** Files: networks as JSON, the XML files of the original ISEE, export to GML and C. */
module isee.reading {
  requires transitive isee.cholsey;
  requires transitive com.fasterxml.jackson.databind;
  requires java.xml;

  exports isee.reading;
}
