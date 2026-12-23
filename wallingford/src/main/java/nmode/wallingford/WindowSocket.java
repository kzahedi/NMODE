package nmode.wallingford;

import java.nio.file.Path;

/** Where the window of NMODE can be reached by other programs of the same person on the same computer. */
public final class WindowSocket {
  private WindowSocket() {}

  /** A socket in the file system. {@code NMODE_SOCKET} puts it somewhere else. */
  public static Path path() {
    String wanted = System.getenv("NMODE_SOCKET");
    return wanted == null || wanted.isBlank()
        ? Path.of(System.getProperty("user.home"), ".nmode", "window.sock")
        : Path.of(wanted);
  }
}
