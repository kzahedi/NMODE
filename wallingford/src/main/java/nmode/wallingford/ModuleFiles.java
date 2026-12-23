package nmode.wallingford;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import nmode.donnington.Spec;
import nmode.reading.FileFormatException;
import nmode.reading.NmodeXml;

/** Plans as files of their own, for using them in several runs. */
public final class ModuleFiles {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String FORMAT = "nmode-plan";

  private ModuleFiles() {}

  /**
   * Reads a plan, or the best individual in an .xml file of the first NMODE.
   *
   * @param robot its sensors and motors, needed because the old files do not name them
   */
  public static NmodeImport.Result read(Path file, Spec robot) throws IOException {
    try {
      if (file.toString().toLowerCase(Locale.ROOT).endsWith(".xml")) {
        return NmodeImport.read(NmodeImport.best(NmodeXml.read(file)), robot);
      }
      return new NmodeImport.Result(plan(Files.readString(file)), List.of());
    } catch (JsonProcessingException e) {
      throw new IOException(file + ": " + e.getOriginalMessage(), e);
    } catch (IllegalArgumentException | FileFormatException e) {
      throw new IOException(e.getMessage().startsWith(file.toString()) ? e.getMessage() : file + ": " + e.getMessage(), e);
    }
  }

  static ModulePlan plan(String text) throws JsonProcessingException {
    if (!(JSON.readTree(text) instanceof ObjectNode root) || !root.path("format").asText().equals(FORMAT)) {
      throw new IllegalArgumentException("\"format\" is not \"" + FORMAT + "\"");
    }
    if (root.path("version").asInt() != 1) {
      throw new IllegalArgumentException("version " + root.path("version") + " is unknown to this program");
    }
    root.remove(List.of("format", "version"));
    return ModulesJson.plan(root);
  }

  static String text(ModulePlan plan) {
    ObjectNode root = JSON.createObjectNode().put("format", FORMAT).put("version", 1);
    root.setAll(ModulesJson.toNode(plan));
    try {
      return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  public static void write(ModulePlan plan, Path file) throws IOException {
    Files.writeString(file, text(plan));
  }
}
