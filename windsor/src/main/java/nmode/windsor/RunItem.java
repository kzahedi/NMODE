package nmode.windsor;

import nmode.donnington.Task;
import nmode.wallingford.RunConfig;
import nmode.wallingford.RunFolder;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** A run in the list at the side. It is opened only when someone selects it. */
final class RunItem {
  final Path path;
  final String name;
  /** The task in words. Runs with the same one stand together. */
  final String group;

  private final int lastGeneration;
  /** Null until it is opened. Only for the thread of the window. */
  RunController run;
  /** Why it cannot be opened, or empty. */
  String problem = "";

  private RunItem(Path path, String group, int lastGeneration) {
    this.path = path;
    this.name = Words.run(path);
    this.group = group;
    this.lastGeneration = lastGeneration;
  }

  static RunItem of(RunController run) {
    var item = new RunItem(run.path(), group(run.config()), 0);
    item.run = run;
    return item;
  }

  /** Reads only what the list shows. */
  static RunItem read(Path folder, Function<String, Task> tasks) throws IOException {
    return new RunItem(folder, group(RunFolder.open(folder, tasks).config()), lastGeneration(folder));
  }

  private static String group(RunConfig config) {
    return Words.task(config.task(), config.taskSettings());
  }

  /** From the last line of the table, without reading all of it. */
  private static int lastGeneration(Path folder) throws IOException {
    try (var file = new RandomAccessFile(folder.resolve("generations.csv").toFile(), "r")) {
      byte[] end = new byte[(int) Math.min(1000, file.length())];
      file.seek(file.length() - end.length);
      file.readFully(end);
      String[] lines = new String(end, StandardCharsets.UTF_8).split("\n");
      String number = lines[lines.length - 1].split(",")[0];
      return number.matches("\\d{1,9}") ? Integer.parseInt(number) : 0;
    }
  }

  /** All runs directly in this folder, in the order of their names. Folders that cannot be read are left out. */
  static List<RunItem> in(Path folder, Function<String, Task> tasks) throws IOException {
    var items = new ArrayList<RunItem>();
    if (!Files.isDirectory(folder)) {
      return items;
    }
    try (var paths = Files.list(folder)) {
      for (Path path : paths.sorted((a, b) -> compare(a, b)).toList()) {
        if (Files.exists(path.resolve("config.json"))) {
          try {
            items.add(read(path, tasks));
          } catch (IOException | IllegalArgumentException e) {
            // Shown when someone opens it by hand.
          }
        }
      }
    }
    return items;
  }

  /** run-10 comes after run-9. */
  private static int compare(Path a, Path b) {
    return sortable(a).compareTo(sortable(b));
  }

  private static String sortable(Path path) {
    String name = path.getFileName().toString();
    return name.matches("run-\\d{1,9}") ? "run-%09d".formatted(Integer.parseInt(name.substring(4))) : name;
  }

  /** The first folder run-1, run-2 and so on after all that exist. */
  static Path next(Path folder) {
    int last = 0;
    String[] names = folder.toFile().list();
    for (String name : names == null ? new String[0] : names) {
      if (name.matches("run-\\d{1,8}")) {
        last = Math.max(last, Integer.parseInt(name.substring(4)));
      }
    }
    return folder.resolve("run-" + (last + 1));
  }

  int generation() {
    return run == null ? lastGeneration : run.history().generations();
  }
}
