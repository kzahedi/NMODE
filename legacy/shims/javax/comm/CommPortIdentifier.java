package javax.comm;

import java.util.Collections;
import java.util.Enumeration;

/** Stand-in for the Java Communications API, which is no longer available. It knows no ports. */
public class CommPortIdentifier {

  public static Enumeration getPortIdentifiers() {
    return Collections.emptyEnumeration();
  }

  public static CommPortIdentifier getPortIdentifier(String name) throws NoSuchPortException {
    throw new NoSuchPortException();
  }

  public String getName() {
    throw new UnsupportedOperationException("no serial ports");
  }

  public Object open(String owner, int timeout) throws PortInUseException {
    throw new UnsupportedOperationException("no serial ports");
  }
}
