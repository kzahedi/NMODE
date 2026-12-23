/** Files: networks as JSON, the XML files of the original ISEE, export to GML and C. */
module nmode.reading {
  requires transitive nmode.cholsey;
  requires transitive com.fasterxml.jackson.databind;
  requires java.xml;

  exports nmode.reading;
}
