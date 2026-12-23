package reference;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimal CSV: comma separated, one header line, no quoting. Doubles are written so that they read back exactly. */
public final class Csv {

  private Csv() {}

  public static PrintWriter write(Path file, String header) throws IOException {
    Files.createDirectories(file.getParent());
    var out = new PrintWriter(Files.newBufferedWriter(file));
    out.print(header + "\n");
    return out;
  }

  public static void row(PrintWriter out, Object... values) {
    var line = new StringBuilder();
    for (Object value : values) {
      if (!line.isEmpty()) {
        line.append(',');
      }
      line.append(value);
    }
    out.print(line.append('\n'));
  }

  public static List<Row> read(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file);
    String[] names = lines.getFirst().split(",");
    var rows = new ArrayList<Row>();
    for (String line : lines.subList(1, lines.size())) {
      String[] cells = line.split(",", -1);
      if (cells.length != names.length) {
        throw new IOException(file + ": expected " + names.length + " values: " + line);
      }
      var values = new LinkedHashMap<String, String>();
      for (int i = 0; i < names.length; i++) {
        values.put(names[i], cells[i]);
      }
      rows.add(new Row(values));
    }
    return rows;
  }

  public record Row(Map<String, String> values) {

    public String text(String name) {
      String value = values.get(name);
      if (value == null) {
        throw new IllegalArgumentException("no column " + name);
      }
      return value;
    }

    public double number(String name) {
      return Double.parseDouble(text(name));
    }

    public int integer(String name) {
      return Integer.parseInt(text(name));
    }
  }
}
