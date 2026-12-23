package nmode.windsor;

import nmode.donnington.Task;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The ready settings. The build copies them from the folder {@code examples} into the program. */
final class Examples {
  record Example(String name, RunConfig config) {}

  private Examples() {}

  static List<Example> all(Function<String, Task> tasks) throws IOException {
    var all = new ArrayList<Example>();
    // A program cannot list its own resources, so the build writes a list.
    for (String file : text("list.txt").lines().toList()) {
      RunConfig config = RunFolder.readConfig(text(file), file, tasks);
      all.add(new Example(Words.task(config.task(), config.taskSettings()), config));
    }
    return List.copyOf(all);
  }

  private static String text(String file) throws IOException {
    try (var in = Examples.class.getResourceAsStream("examples/" + file)) {
      if (in == null) {
        throw new FileNotFoundException("The program lacks its file examples/" + file);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
