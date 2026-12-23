package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;

import addon.netconverter.NetConverter;
import cholsey.Net;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The networks are built from the CSV files here, while the recorder read them from XML like the old program. */
class ExportReferenceTest {

  @TempDir Path temp;

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  static List<String> networks() {
    return Exports.NETWORKS;
  }

  @ParameterizedTest
  @MethodSource("networks")
  void gmlIsReproduced(String name) throws Exception {
    check(name, NetConverter.STYLE_GML, ".gml");
  }

  @ParameterizedTest
  @MethodSource("networks")
  void cCodeIsReproduced(String name) throws Exception {
    check(name, NetConverter.STYLE_STANDARD_C, ".c");
  }

  private void check(String name, int style, String extension) throws Exception {
    Net net = NetworkReferenceTest.build(TestData.folder("networks").resolve(name));
    Path file = temp.resolve(name + extension);
    Exports.export(net, style, file);
    String expected = Files.readString(TestData.folder("exports").resolve(name + extension));
    assertEquals(expected, Files.readString(file).replace(System.lineSeparator(), "\n"));
  }
}
