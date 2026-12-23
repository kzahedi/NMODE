package com.mindprod.ledatastream;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Little-endian output, a stand-in for the original library, with the methods ISEE uses. */
public class LEDataOutputStream {
  private final DataOutputStream out;

  public LEDataOutputStream(OutputStream out) {
    this.out = new DataOutputStream(out);
  }

  public void writeShort(int value) throws IOException {
    out.writeShort(Short.reverseBytes((short) value));
  }

  public void writeInt(int value) throws IOException {
    out.writeInt(Integer.reverseBytes(value));
  }

  public void writeLong(long value) throws IOException {
    out.writeLong(Long.reverseBytes(value));
  }

  public void writeFloat(float value) throws IOException {
    out.writeInt(Integer.reverseBytes(Float.floatToIntBits(value)));
  }

  public void flush() throws IOException {
    out.flush();
  }

  public void writeDouble(double value) throws IOException {
    out.writeLong(Long.reverseBytes(Double.doubleToLongBits(value)));
  }
}
