package nmode.windsor;

import nmode.brightwell.Basins;
import nmode.brightwell.Bifurcation;
import nmode.brightwell.Centrality;
import nmode.brightwell.Liapunov;
import nmode.brightwell.PeriodMap;
import nmode.brightwell.ReturnMap;
import nmode.brightwell.Transient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The result of a calculation.
 *
 * @param data one of the records of brightwell
 * @param coarse whether this is only the first quick picture
 */
record Outcome(Plan plan, Object data, boolean coarse) {
  /** Writes the same table as the command line. */
  void writeCsv(Path file) throws IOException {
    try (var out = Files.newBufferedWriter(file)) {
      switch (data) {
        case Transient t -> t.writeCsv(out);
        case Bifurcation b -> b.writeCsv(out);
        case Basins b -> b.writeCsv(out);
        case PeriodMap p -> p.writeCsv(out);
        case ReturnMap r -> r.writeCsv(out);
        case Liapunov l -> l.writeCsv(out);
        case Centrality c -> c.writeCsv(out);
        default -> throw new IllegalStateException("No table for " + data.getClass());
      }
    }
  }
}
