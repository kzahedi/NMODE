package reference;

import Evolution.EvoObject;
import Evolution.Pole.Pole;
import Evolution.Population;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The old evolution on the old pole simulator with the old default settings: how well does it learn?
 *
 * <p>{@code Baseline <folder>} runs everything and writes generations.csv. The old code has global state, so the runs
 * are spread over several Java processes, not threads.
 *
 * <p>"Default" means the values in the constructors of Population and Pole: 50 individuals, trials of 1000 steps. The
 * EvoSun window sets 35 individuals and 2000 steps instead (EvoSun.java:82, EvoCtrlPanel.java:136).
 */
public final class Baseline {
  static final int RUNS = 30;
  static final int GENERATIONS = 200;
  static final int POPULATION = 50;
  private static final String HEADER = "run,generation,individuals,bestFitness,meanFitness,bestNeurons,bestSynapses";

  private Baseline() {}

  public static void main(String[] args) throws IOException, InterruptedException {
    if (args.length == 3) {
      runSome(Path.of(args[0]), Integer.parseInt(args[1]), Integer.parseInt(args[2]));
      return;
    }
    Path folder = Path.of(args[0]);
    Path file = folder.resolve("generations.csv");
    runAll(folder, file);
    print(file);
    Path reference = Path.of(System.getProperty("reference.dir"), "baseline", "generations.csv");
    if (!Files.isSameFile(file, reference)) {
      long at = Files.mismatch(file, reference);
      if (at >= 0) {
        throw new IOException(file + " differs from " + reference + " at byte " + at);
      }
      System.out.println("Identical to the reference.");
    }
  }

  private static void runAll(Path folder, Path file) throws IOException, InterruptedException {
    Files.createDirectories(folder);
    // Leaves two processors for everything else.
    int workers = Math.clamp(Runtime.getRuntime().availableProcessors() - 2, 1, RUNS);
    var processes = new ArrayList<Process>();
    var parts = new ArrayList<Path>();
    for (int w = 0; w < workers; w++) {
      Path part = Files.createTempFile("baseline", ".csv");
      parts.add(part);
      processes.add(
          new ProcessBuilder(
                  Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                  "-Djava.awt.headless=true",
                  "-XX:+UseSerialGC",
                  "-cp",
                  System.getProperty("java.class.path"),
                  Baseline.class.getName(),
                  part.toString(),
                  Integer.toString(w),
                  Integer.toString(workers))
              .inheritIO()
              .start());
    }
    for (Process process : processes) {
      if (process.waitFor() != 0) {
        throw new IOException("a baseline process failed");
      }
    }
    var lines = new ArrayList<String>();
    for (Path part : parts) {
      lines.addAll(Files.readAllLines(part));
      Files.delete(part);
    }
    lines.sort((a, b) -> compare(a.split(","), b.split(",")));
    lines.addFirst(HEADER);
    Files.writeString(file, String.join("\n", lines) + "\n");
  }

  private static int compare(String[] a, String[] b) {
    int byRun = Integer.compare(Integer.parseInt(a[0]), Integer.parseInt(b[0]));
    return byRun != 0 ? byRun : Integer.compare(Integer.parseInt(a[1]), Integer.parseInt(b[1]));
  }

  private static void runSome(Path file, int first, int step) throws IOException {
    Old.silence();
    try (var out = new PrintWriter(Files.newBufferedWriter(file))) {
      for (int run = first; run < RUNS; run += step) {
        run(run, GENERATIONS, out);
      }
    }
  }

  public static void run(int run, int generations, PrintWriter out) {
    var population = Old.population("run" + run, POPULATION, 10_000L + 10 * run);
    Pole pole = Old.pole(10_002L + 10 * run);
    run(run, generations, population, pole, new Random(10_003L + 10 * run), out);
  }

  /** The generation loop of Evolution.evoStep. Old.evaluate replaces the way through XML and the network. */
  static void run(int run, int generations, Population population, Pole pole, Random random, PrintWriter out) {
    for (int generation = 1; generation <= generations; generation++) {
      population.reproduction();
      population.variation();
      Old.evaluate(population, pole, random);
      List<EvoObject> all = Old.individuals(population);
      EvoObject best = all.getFirst();
      for (EvoObject e : all) {
        if (e.getOutPerf() > best.getOutPerf()) {
          best = e;
        }
      }
      Csv.row(
          out, run, generation, all.size(), best.getOutPerf(), population.avgOutPerf(), best.getNet().size(),
          Networks.synapses(best.getNet()).size());
      population.selection();
    }
  }

  private static double median(double[] sorted) {
    int half = sorted.length / 2;
    return sorted.length % 2 == 1 ? sorted[half] : (sorted[half - 1] + sorted[half]) / 2;
  }

  private static void print(Path file) throws IOException {
    List<Csv.Row> rows = Csv.read(file);
    System.out.println("generation  best fitness: median  lowest  highest | mean fitness: median");
    for (int generation : new int[] {1, 10, 50, 100, 200}) {
      var now = rows.stream().filter(r -> r.integer("generation") == generation).toList();
      double[] best = now.stream().mapToDouble(r -> r.number("bestFitness")).sorted().toArray();
      double[] mean = now.stream().mapToDouble(r -> r.number("meanFitness")).sorted().toArray();
      System.out.printf(
          Locale.ROOT, "%10d  %20.2f  %6.2f  %7.2f | %20.2f%n", generation, median(best), best[0],
          best[best.length - 1], median(mean));
    }
    System.out.println("evaluations: " + rows.stream().mapToInt(r -> r.integer("individuals")).sum());
  }
}
