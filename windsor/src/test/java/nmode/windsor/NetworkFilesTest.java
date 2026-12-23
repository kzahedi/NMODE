package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NetworkFilesTest {
  @TempDir Path temp;

  @Test
  void writesAllKindsAndReadsJsonBack() throws IOException {
    Path json = temp.resolve("my net.json");
    NetworkFiles.write(EditsTest.SMALL, json);
    assertEquals(EditsTest.SMALL, NetworkFiles.read(json));
    NetworkFiles.write(EditsTest.SMALL, temp.resolve("a.gml"));
    assertTrue(Files.readString(temp.resolve("a.gml")).contains("graph"));
    NetworkFiles.write(EditsTest.SMALL, temp.resolve("4027-best net.c"));
    assertTrue(Files.readString(temp.resolve("4027-best net.c")).contains("network_4027_best_net_step"));
  }

  @Test
  void readsOldXml() throws IOException {
    try (var files = Files.walk(Path.of(System.getProperty("reference.dir"), "networks"))) {
      Path xml = files.filter(f -> f.toString().endsWith(".xml")).findFirst().orElseThrow();
      assertTrue(NetworkFiles.read(xml).neurons().size() > 1);
    }
  }

  @Test
  void otherEndingsAreRefused() {
    assertThrows(IOException.class, () -> NetworkFiles.write(EditsTest.SMALL, temp.resolve("a.png")));
    assertThrows(IOException.class, () -> NetworkFiles.read(temp.resolve("noending")));
  }
}
