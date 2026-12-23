/** The application: evolves networks and runs them, in one window. */
module nmode.windsor {
  requires nmode.brightwell;
  requires nmode.cholsey;
  requires nmode.reading;
  requires nmode.donnington;
  requires nmode.wallingford;
  requires java.desktop;
  requires javafx.controls;

  exports nmode.windsor to
      javafx.graphics;
}
