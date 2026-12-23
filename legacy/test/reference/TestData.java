package reference;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class TestData {
  /** Allows for sin, cos and exp differing in the last digits between platforms. */
  static final double TOLERANCE = 1e-12;

  private TestData() {}

  static Path folder(String name) {
    return Path.of(System.getProperty("reference.dir"), name);
  }

  static List<Path> networks() throws IOException {
    try (var folders = Files.list(folder("networks"))) {
      return folders.filter(Files::isDirectory).sorted().toList();
    }
  }

  static void assertClose(double expected, double actual, double tolerance, String what) {
    double allowed = tolerance * Math.max(1, Math.abs(expected));
    assertTrue(Math.abs(expected - actual) <= allowed, () -> what + ": expected " + expected + ", got " + actual);
  }
}
