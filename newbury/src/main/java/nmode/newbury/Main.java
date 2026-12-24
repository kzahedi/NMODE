package nmode.newbury;

import nmode.reading.FileFormatException;
import java.io.IOException;
import java.io.PrintStream;
import java.util.Arrays;
import java.util.List;

/** {@code nmode <command> ...}. This and the window are the only places that end the program. */
public final class Main {
  static final String HELP =
      """
      NMODE: evolves neural networks that control simulated robots.

        nmode tasks                          lists the tasks and their settings
        nmode settings                       lists the settings of the evolution

        nmode experiments                    lists your own experiments and their settings
        nmode new <Name> --robot <file>      begins an experiment with a robot of YARS
             --yars <program>               only needed the first time
        nmode allow <folder> [--yes]         shows the experiment in a run from someone else, and lets it run here

        nmode run <folder> --task <name>     starts an evolution and writes it to the folder;
                                             the name of a task or experiment, or a .java file
        nmode run <folder> --config <file>   the same, with everything from a file like config.json
             --generations <n>              how many (200)
             --target <fitness>             stops earlier, once the best network reaches this
             --set <name>=<value>           changes a setting of the task or the evolution, may repeat
             --seed <n>  --threads <n>
             --start <network>              begins with this network
             --transfer tanh|sigmoid  --synapses conventional|dynamic  --rule <name>
             --mirror <word>/<word>, like left/right: both sides share one controller
             --modules <file>: a plan of modules, or an .xml file of the first NMODE
        nmode resume <folder>                goes on with a run
             --generations <n>              until this generation (200 more)
             --target <fitness>  --threads <n>

        nmode replay <network> --task <name> tries a network and prints the fitness of each trial
        nmode replay <folder> [--id <n>]     the same for a network of a run, the best one or this individual
             --trials <n>  --seed <n>  --set <name>=<value>
             --trace <file>                 writes sensors, motors and all outputs of the first trial as CSV

        nmode show <network>                 lists the neurons and synapses with their numbers
        nmode analyse <what> <network>       calculates a table, as CSV
             transient                      outputs over time
             bifurcation, liapunov          for changing values of --vary
             basins, periods                for --vary, or for --vary and --and together
             returnmap, centrality
             --vary <what>=<from>:<to>      what is bias<n>, weight<n>, input<n> or start<n>
             --points <n>  --warmup <n>  --steps <n>  --inputs <x>,<y>,...  --neuron <n>
             --sweep restart|random|up|down  --other <n>  --delay <n>  --maxperiod <n>  --seed <n>
             --to <file>

        nmode convert <from> <to>            network files: .xml (old) or .json to .json, .gml or .c
        nmode extract <evolution.xml>        lists what is in an old evolution file
             --generation <n> --population <n> --index <n> --to <file>
        nmode extract <folder> --id <n> --to <file>

        nmode mcp                            lets an assistant like Claude use the open window

      A network is a .json file or an .xml file of the original ISEE.
      """;

  private Main() {}

  public static void main(String[] args) {
    System.exit(run(System.out, System.err, args));
  }

  /** Returns the exit code: 0 for success, 1 if something went wrong, 2 if the command was not understood. */
  static int run(PrintStream out, PrintStream err, String... args) {
    if (args.length == 0 || List.of("help", "--help", "-h").contains(args[0])) {
      out.print(HELP);
      return 0;
    }
    List<String> rest = Arrays.asList(args).subList(1, args.length);
    try {
      switch (args[0]) {
        case "tasks" -> Settings.printTasks(out, rest);
        case "settings" -> Settings.printEvolution(out, rest);
        case "experiments" -> Settings.printExperiments(out, rest);
        case "new" -> Settings.begin(out, rest);
        case "allow" -> Settings.allow(out, rest);
        case "run" -> new Runs(out).run(rest);
        case "resume" -> new Runs(out).resume(rest);
        case "replay" -> Replay.replay(out, rest);
        case "show" -> Analyse.show(out, rest);
        case "analyse" -> Analyse.analyse(out, rest);
        case "convert" -> Convert.convert(out, rest);
        case "extract" -> Convert.extract(out, rest);
        case "mcp" -> Mcp.serve(rest);
        default -> throw new UsageException("Unknown command " + args[0] + ". Try: nmode help");
      }
      return 0;
    } catch (UsageException e) {
      err.println(e.getMessage());
      return 2;
    } catch (java.nio.file.NoSuchFileException e) {
      err.println("There is no file " + e.getMessage());
      return 1;
    } catch (IOException | FileFormatException | IllegalArgumentException | IllegalStateException e) {
      err.println(e.getMessage());
      return 1;
    } catch (InterruptedException e) {
      err.println("Interrupted");
      return 1;
    }
  }
}
