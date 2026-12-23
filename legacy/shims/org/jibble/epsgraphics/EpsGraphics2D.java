package org.jibble.epsgraphics;

import java.awt.Color;
import java.awt.Image;
import java.awt.image.ImageObserver;
import java.io.IOException;
import java.io.OutputStream;

/** Stand-in for the EPS library, which is no longer available. EPS export does not work. */
public class EpsGraphics2D {

  public EpsGraphics2D(String title, OutputStream out, int minX, int minY, int maxX, int maxY)
      throws IOException {
    throw new IOException("EPS export is not available: the library no longer exists");
  }

  public boolean drawImage(Image image, int x, int y, Color background, ImageObserver observer) {
    return false;
  }

  public void flush() throws IOException {
  }

  public void close() throws IOException {
  }
}
