package nmode.donnington;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YARS looks for shapes in the folder of its program, so a robot with shapes of its own would need full paths and could not
 * move to another computer. Here a shape is found next to the robot's file, too.
 */
final class RobotFile {
  private static final Pattern FILES = Pattern.compile("(\"(?:filename|\\$include)\"\\s*:\\s*\")([^\"/\\\\][^\"\\\\]*)(\")");

  private RobotFile() {}

  /** The same file, or a copy with full paths that disappears with this program. */
  static Path complete(Path robot) {
    try {
      String text = Files.readString(robot);
      Path folder = robot.toAbsolutePath().getParent();
      String complete =
          FILES.matcher(text)
              .replaceAll(
                  found -> {
                    Path there = folder.resolve(found.group(2)).normalize();
                    return Matcher.quoteReplacement(
                        Files.exists(there) ? found.group(1) + there + found.group(3) : found.group());
                  });
      if (complete.equals(text)) {
        return robot;
      }
      Path copy = Files.createTempFile("nmode-robot", ".json");
      copy.toFile().deleteOnExit();
      Files.writeString(copy, complete);
      return copy;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
