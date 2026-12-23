package reference;

import addon.netconverter.NetConverter;
import cholsey.Net;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import util.io.XMLHandler;

/**
 * Some of the networks in /reference/networks in the two export formats that are kept, GML and C.
 *
 * <p>The C code does not compile as it is, because its {@code #include <math.h>} and its {@code main} are commented
 * out. With the header it runs, but it computes something else than the network: it leaves out kappa and the bias of
 * input neurons, uses sigmoid(2x) for sigmoid(x), applies the transfer function to read buffers and does not learn. See
 * {@code LearningAndExportBugsTest}.
 *
 * <p>The parser complains that the elements are not declared, because the XML of a single network has no grammar.
 */
public final class Exports {
  /** tanh; sigmoid; dynamic synapses; read buffer; dynamic synapses and read buffer. */
  static final List<String> NETWORKS = List.of("net-000", "net-001", "net-003", "net-004", "net-019");

  private Exports() {}

  static void record(Path networks, Path folder) throws IOException {
    Files.createDirectories(folder);
    for (String name : NETWORKS) {
      Net net;
      try (var in = Files.newInputStream(networks.resolve(name).resolve("network.xml"))) {
        net = new XMLHandler().readNetFromInputStream(in);
      }
      export(net, NetConverter.STYLE_GML, folder.resolve(name + ".gml"));
      export(net, NetConverter.STYLE_STANDARD_C, folder.resolve(name + ".c"));
    }
  }

  static void export(Net net, int style, Path file) {
    var converter = new NetConverter(style);
    converter.init(file.toString());
    converter.setNet(net);
    converter.createCode();
    converter.deinit();
  }
}
