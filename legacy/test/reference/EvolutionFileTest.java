package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import cholsey.Net;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import util.io.EvoTaskXMLHandler;

class EvolutionFileTest {

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  @Test
  void oldReaderFindsEveryNetwork() throws Exception {
    List<Csv.Row> rows = Csv.read(TestData.folder("files").resolve("evolution.csv"));
    String file = TestData.folder("files").resolve("evolution.xml").toString();
    var reader = new EvoTaskXMLHandler();
    for (Csv.Row row : rows) {
      Net net =
          reader.readNetFromFile(file, row.integer("generation"), row.integer("population"), row.integer("index"));
      assertNotNull(net, row.toString());
      assertEquals(row.integer("neurons"), net.size(), row.toString());
      assertEquals(row.integer("synapses"), Networks.synapses(net).size(), row.toString());
    }
  }
}
