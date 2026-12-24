package nmode.donnington;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** What the program remembers on this computer, in {@code .nmode} in the home folder. */
final class Home {
  private static final String YARS = "yars";

  private Home() {}

  static Path file(String name) {
    String other = System.getProperty("nmode.home", System.getenv("NMODE_HOME"));
    return (other == null ? Path.of(System.getProperty("user.home"), ".nmode") : Path.of(other)).resolve(name);
  }

  /** The program yars: from the environment variable NMODE_YARS, or the last one that worked, or empty. */
  static String yars() {
    String given = System.getenv("NMODE_YARS");
    if (given != null) {
      return given;
    }
    try {
      return Files.exists(file(YARS)) ? Files.readString(file(YARS)).strip() : "";
    } catch (IOException e) {
      return "";
    }
  }

  static synchronized void rememberYars(String program) {
    if (!program.equals(yars())) {
      try {
        Files.createDirectories(file(YARS).getParent());
        Files.writeString(file(YARS), program + "\n");
      } catch (IOException e) {
        // Then it has to be chosen again next time.
      }
    }
  }
}
