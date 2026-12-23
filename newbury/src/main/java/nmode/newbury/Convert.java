package nmode.newbury;

import nmode.cholsey.Genome;
import nmode.donnington.Tasks;
import nmode.reading.CExport;
import nmode.reading.Gml;
import nmode.reading.Individual;
import nmode.reading.NetworkJson;
import nmode.reading.OldXml;
import nmode.wallingford.RunFolder;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Reads and writes network files by the end of their name, and takes networks out of runs. */
final class Convert {
  private Convert() {}

  static Genome read(Path file) throws IOException {
    return switch (ending(file)) {
      case "json" -> NetworkJson.read(file);
      case "xml" -> OldXml.readNetwork(file);
      default -> throw new UsageException("Networks are read from .json or .xml, not from " + file);
    };
  }

  static void write(Genome genome, Path file) throws IOException {
    switch (ending(file)) {
      case "json" -> NetworkJson.write(genome, file);
      case "gml" -> Files.writeString(file, Gml.toGml(genome));
      case "c" -> Files.writeString(file, CExport.toC(genome, name(file)));
      default -> throw new UsageException("Networks are written to .json, .gml or .c, not to " + file);
    }
  }

  private static String ending(Path file) {
    String name = file.getFileName().toString();
    return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
  }

  private static String name(Path file) {
    String name = file.getFileName().toString();
    return name.substring(0, name.lastIndexOf('.'));
  }

  static void convert(PrintStream out, List<String> args) throws IOException {
    var arguments = new Arguments(args, List.of());
    Path from = Path.of(arguments.next("the file to read"));
    Path to = Path.of(arguments.next("the file to write"));
    arguments.end();
    write(read(from), to);
    out.println("Wrote " + to);
  }

  static void extract(PrintStream out, List<String> args) throws IOException {
    var arguments = new Arguments(args, List.of("generation", "population", "index", "id", "to"));
    Path from = Path.of(arguments.next("an old evolution file or the folder of a run"));
    arguments.end();
    String to = arguments.text("to", null);
    if (Files.isDirectory(from)) {
      long id = arguments.whole("id", -1);
      if (id < 0 || to == null) {
        throw new UsageException("Give --id and --to");
      }
      write(RunFolder.open(from, Tasks::named).genome(id), Path.of(to));
      out.println("Wrote " + to);
      return;
    }
    long generation = arguments.whole("generation", -1);
    long population = arguments.whole("population", to == null ? -1 : 0);
    long index = arguments.whole("index", to == null ? -1 : 0);
    try (var individuals = OldXml.individuals(from)) {
      var chosen =
          individuals
              .filter(i -> generation < 0 || i.generation() == generation)
              .filter(i -> population < 0 || i.populationIndex() == population)
              .filter(i -> index < 0 || i.index() == index);
      if (to == null) {
        out.println("generation  population  index       pin    parent   age      fitness   after costs  neurons");
        chosen.forEach(i -> print(out, i));
        return;
      }
      if (generation < 0) {
        throw new UsageException("Give --generation as well");
      }
      Individual found =
          chosen
              .findFirst()
              .orElseThrow(() -> new IllegalArgumentException("There is no such individual in " + from));
      write(found.genome(), Path.of(to));
      out.println("Wrote " + to);
    }
  }

  private static void print(PrintStream out, Individual i) {
    out.printf(
        Locale.ROOT, "%10d  %10d  %5d %9d %9d %5d %12.3f %13.3f %8d%n", i.generation(), i.populationIndex(), i.index(),
        i.pin(), i.parentPin(), i.age(), i.outputPerformance(), i.systemPerformance(), i.genome().neurons().size());
  }
}
