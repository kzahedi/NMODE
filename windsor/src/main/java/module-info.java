/** The application: evolves networks and runs them, in one window. */
module isee.windsor {
  requires isee.brightwell;
  requires isee.cholsey;
  requires isee.reading;
  requires isee.donnington;
  requires isee.wallingford;
  requires java.desktop;
  requires javafx.controls;

  exports isee.windsor to
      javafx.graphics;
}
