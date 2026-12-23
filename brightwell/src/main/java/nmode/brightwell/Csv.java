package nmode.brightwell;

import java.io.IOException;

/** Writes numbers so that they read back exactly. */
final class Csv {
  private Csv() {}

  static void row(Appendable out, Object... values) throws IOException {
    for (int i = 0; i < values.length; i++) {
      out.append(i == 0 ? "" : ",").append(String.valueOf(values[i]));
    }
    out.append('\n');
  }
}
