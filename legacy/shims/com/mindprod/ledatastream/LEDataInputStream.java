package com.mindprod.ledatastream;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Little-endian input, a stand-in for the original library, with the methods ISEE uses. */
public class LEDataInputStream {
  private final DataInputStream in;

  public LEDataInputStream(InputStream in) {
    this.in = new DataInputStream(in);
  }

  public byte readByte() throws IOException {
    return in.readByte();
  }

  public int readInt() throws IOException {
    return Integer.reverseBytes(in.readInt());
  }

  public double readDouble() throws IOException {
    return Double.longBitsToDouble(Long.reverseBytes(in.readLong()));
  }
}
