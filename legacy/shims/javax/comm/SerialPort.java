package javax.comm;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Stand-in for the Java Communications API, which is no longer available. */
public abstract class SerialPort {
  public static final int DATABITS_5 = 5;
  public static final int DATABITS_6 = 6;
  public static final int DATABITS_7 = 7;
  public static final int DATABITS_8 = 8;
  public static final int STOPBITS_1 = 1;
  public static final int STOPBITS_2 = 2;
  public static final int STOPBITS_1_5 = 3;
  public static final int PARITY_NONE = 0;
  public static final int PARITY_ODD = 1;
  public static final int PARITY_EVEN = 2;
  public static final int PARITY_MARK = 3;
  public static final int PARITY_SPACE = 4;
  public static final int FLOWCONTROL_NONE = 0;
  public static final int FLOWCONTROL_RTSCTS_IN = 1;
  public static final int FLOWCONTROL_RTSCTS_OUT = 2;
  public static final int FLOWCONTROL_XONXOFF_IN = 4;
  public static final int FLOWCONTROL_XONXOFF_OUT = 8;

  public abstract void setSerialPortParams(int baudRate, int dataBits, int stopBits, int parity)
      throws UnsupportedCommOperationException;

  public abstract void setFlowControlMode(int mode) throws UnsupportedCommOperationException;

  public abstract void enableReceiveTimeout(int timeout) throws UnsupportedCommOperationException;

  public abstract InputStream getInputStream() throws IOException;

  public abstract OutputStream getOutputStream() throws IOException;

  public abstract void close();
}
