package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The checks of {@link NetworkReferenceTest} for the networks in /reference/special-networks. */
class SpecialNetworkReferenceTest {
  private final NetworkReferenceTest checks = new NetworkReferenceTest();

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  static List<Path> networks() throws Exception {
    try (var folders = Files.list(TestData.folder("special-networks"))) {
      return folders.filter(Files::isDirectory).sorted().toList();
    }
  }

  @Test
  void allNetworksAreThere() throws Exception {
    var names = networks().stream().map(folder -> folder.getFileName().toString()).toList();
    assertEquals(SpecialNetworks.networks().keySet().stream().sorted().toList(), names);
  }

  @ParameterizedTest
  @MethodSource("networks")
  void everyStepIsReproduced(Path folder) throws Exception {
    checks.everyStepIsReproduced(folder);
  }

  @ParameterizedTest
  @MethodSource("networks")
  void xmlHoldsTheSameNetworkExceptNegativeKappa(Path folder) throws Exception {
    checks.xmlHoldsTheSameNetworkExceptNegativeKappa(folder);
  }
}
