package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.reading.CExport;
import nmode.reading.Gml;
import nmode.reading.NetworkJson;
import nmode.reading.OldXml;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Reads and writes network files by the end of their name. */
final class NetworkFiles {
  private NetworkFiles() {}

  static Genome read(Path file) throws IOException {
    return switch (ending(file)) {
      case "json" -> NetworkJson.read(file);
      case "xml" -> OldXml.readNetwork(file);
      default -> throw new IOException("Networks are read from .json or .xml, not from " + file.getFileName());
    };
  }

  static void write(Genome genome, Path file) throws IOException {
    switch (ending(file)) {
      case "json" -> NetworkJson.write(genome, file);
      case "gml" -> Files.writeString(file, Gml.toGml(genome));
      case "c" -> Files.writeString(file, CExport.toC(genome, nameInC(file)));
      default -> throw new IOException("Networks are written to .json, .gml or .c, not to " + file.getFileName());
    }
  }

  private static String ending(Path file) {
    String name = file.getFileName().toString();
    return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
  }

  /** C allows less in a name than a file system. */
  static String nameInC(Path file) {
    String name = file.getFileName().toString();
    String plain = name.substring(0, name.lastIndexOf('.')).replaceAll("[^A-Za-z0-9_]", "_");
    return plain.matches("[A-Za-z].*") ? plain : "network_" + plain;
  }
}
