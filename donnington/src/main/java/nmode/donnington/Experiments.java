package nmode.donnington;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.module.ResolvedModule;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Finds the files with an {@link Experiment} in a folder, compiles them and makes tasks of them. A file that has changed is
 * compiled again the next time someone asks for it.
 *
 * <p>An experiment is a program and can do whatever its user can. So one that comes with a run, and was never used here from
 * a file, has to be allowed first.
 */
public final class Experiments {
  private static final String ENDING = ".java";
  /** In the first line of the file, so that the numbers of the lines stay right. */
  private static final String IMPORTS =
      "import module java.base; import static java.lang.Math.*; import nmode.donnington.Experiment; import nmode.donnington.Walk; ";
  private static final String ALLOWED = "experiments-allowed";
  private static final Map<String, Task> KNOWN = new ConcurrentHashMap<>();

  private final Path folder;

  /** @param folder with the files, each directly in it or in a folder of its own */
  public Experiments(Path folder) {
    this.folder = folder;
  }

  /** From the environment variable NMODE_EXPERIMENTS, or NMODE/experiments in the home folder. */
  public static Path usualFolder() {
    String given = System.getenv("NMODE_EXPERIMENTS");
    return given != null ? Path.of(given) : Path.of(System.getProperty("user.home"), "NMODE", "experiments");
  }

  public Path folder() {
    return folder;
  }

  /** All files, sorted by name. Empty if there is no folder. */
  public List<Path> files() {
    if (!Files.isDirectory(folder)) {
      return List.of();
    }
    try (var all = Files.walk(folder, 2)) {
      return all.filter(f -> f.toString().endsWith(ENDING) && Files.isRegularFile(f))
          .sorted((a, b) -> name(a).compareToIgnoreCase(name(b)))
          .toList();
    } catch (IOException e) {
      return List.of();
    }
  }

  public static String name(Path file) {
    String name = file.getFileName().toString();
    return name.endsWith(ENDING) ? name.substring(0, name.length() - ENDING.length()) : name;
  }

  /** A built-in task, an experiment in the folder, or the one in this file, if the name ends with .java. */
  public Task named(String name) {
    if (name.endsWith(ENDING)) {
      return from(Path.of(name));
    }
    if (Tasks.all().stream().anyMatch(t -> t.name().equals(name))) {
      return Tasks.named(name);
    }
    List<Path> found = files().stream().filter(f -> name(f).equals(name)).toList();
    if (found.isEmpty()) {
      throw new IllegalArgumentException(
          "Unknown task \"%s\". Known: %s, and the experiments in %s: %s".formatted(
              name, Tasks.all().stream().map(Task::name).toList(), folder, files().stream().map(Experiments::name).toList()));
    }
    if (found.size() > 1) {
      throw new IllegalArgumentException("There are several experiments \"%s\": %s".formatted(name, found));
    }
    return from(found.getFirst());
  }

  /** The experiment in this file. Whoever names the file also allows it. */
  public static Task from(Path file) {
    String source;
    try {
      source = Files.readString(file);
    } catch (IOException e) {
      throw new IllegalArgumentException("The experiment cannot be read: " + file, e);
    }
    Task task = make(name(file), source, file.toAbsolutePath().getParent());
    allow(source);
    return task;
  }

  /** The experiment that a run brings along. */
  public static Task saved(String name, String source) {
    if (!allowed().contains(hash(source))) {
      throw new IllegalArgumentException(
          "it brings its own program, %s.java, which was never used on this computer. To read it and then allow it: nmode allow <folder of the run>"
              .formatted(name));
    }
    return make(name, source, null);
  }

  private static Task make(String name, String source, Path in) {
    if (Tasks.all().stream().anyMatch(t -> t.name().equals(name))) {
      throw new IllegalArgumentException("\"%s\" is a task of NMODE. Give the experiment another name".formatted(name));
    }
    return KNOWN.computeIfAbsent(
        name + "\n" + in + "\n" + Home.yars() + "\n" + source,
        k -> new ExperimentTask(name, source, compile(name, source), in, Yars::new));
  }

  // ---- What may run

  private static List<String> allowed() {
    try {
      Path file = Home.file(ALLOWED);
      return Files.exists(file) ? Files.readAllLines(file) : List.of();
    } catch (IOException e) {
      return List.of();
    }
  }

  public static synchronized void allow(String source) {
    String hash = hash(source);
    if (allowed().contains(hash)) {
      return;
    }
    try {
      Path file = Home.file(ALLOWED);
      Files.createDirectories(file.getParent());
      Files.writeString(file, hash + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new IllegalArgumentException("Cannot write to " + Home.file(ALLOWED), e);
    }
  }

  private static String hash(String source) {
    try {
      return HexFormat.of().formatHex(
          MessageDigest.getInstance("SHA-256").digest(source.stripTrailing().getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  // ---- The compiler

  static Class<? extends Experiment> compile(String name, String source) {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    if (compiler == null) {
      throw new IllegalStateException("This Java cannot compile experiments. Use a JDK");
    }
    var problems = new DiagnosticCollector<JavaFileObject>();
    var classes = new HashMap<String, ByteArrayOutputStream>();
    var file =
        new SimpleJavaFileObject(URI.create("string:///" + name.replaceAll("[^A-Za-z0-9_$]", "_") + ENDING), JavaFileObject.Kind.SOURCE) {
          @Override
          public CharSequence getCharContent(boolean ignore) {
            return IMPORTS + source;
          }
        };
    try (var files = new InMemory(compiler.getStandardFileManager(problems, Locale.ENGLISH, StandardCharsets.UTF_8), classes)) {
      if (!compiler.getTask(null, files, problems, options(), null, List.of(file)).call()) {
        throw new IllegalArgumentException(
            problems.getDiagnostics().stream()
                .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> "%s.java, line %d: %s".formatted(name, d.getLineNumber(), message(d)))
                .collect(Collectors.joining("\n")));
      }
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    return find(name, classes);
  }

  private static String message(Diagnostic<? extends JavaFileObject> d) {
    String text = d.getMessage(Locale.ENGLISH).replaceAll("\\s*\n\\s*", "; ");
    return d.getCode().contains("illegal.forward.ref")
        ? text + ". Put the settings into a constructor: it knows all sensors, also those further down"
        : text;
  }

  private static Class<? extends Experiment> find(String name, Map<String, ByteArrayOutputStream> classes) {
    var loader =
        new ClassLoader(Experiment.class.getClassLoader()) {
          @Override
          protected Class<?> findClass(String wanted) throws ClassNotFoundException {
            ByteArrayOutputStream code = classes.get(wanted);
            if (code == null) {
              throw new ClassNotFoundException(wanted);
            }
            return defineClass(wanted, code.toByteArray(), 0, code.size());
          }
        };
    var found = new ArrayList<Class<? extends Experiment>>();
    try {
      for (String each : classes.keySet()) {
        Class<?> type = loader.loadClass(each);
        if (type.getSuperclass() == Experiment.class) {
          found.add(type.asSubclass(Experiment.class));
        }
      }
    } catch (ClassNotFoundException | LinkageError e) {
      throw new IllegalArgumentException(name + ".java: " + e, e);
    }
    if (found.size() != 1) {
      throw new IllegalArgumentException(
          name + ".java must have one class that extends Experiment, like: class " + name + " extends Experiment { ... }");
    }
    return found.getFirst();
  }

  /** So that the compiler finds {@link Experiment}, whether the program runs as modules, in its own package or in a test. */
  private static List<String> options() {
    var options = new ArrayList<>(List.of("-proc:none", "-Xlint:none"));
    Module here = Experiment.class.getModule();
    if (!here.isNamed()) {
      options.addAll(List.of("-classpath", System.getProperty("java.class.path")));
      return options;
    }
    String places =
        here.getLayer().configuration().modules().stream()
            .map(ResolvedModule::reference)
            .flatMap(r -> r.location().stream())
            .filter(l -> "file".equals(l.getScheme()))
            .map(l -> Path.of(l).toString())
            .collect(Collectors.joining(System.getProperty("path.separator")));
    if (!places.isEmpty()) {
      options.addAll(List.of("--module-path", places));
    }
    options.addAll(List.of("--add-modules", here.getName()));
    return options;
  }

  private static final class InMemory extends ForwardingJavaFileManager<JavaFileManager> {
    private final Map<String, ByteArrayOutputStream> classes;

    InMemory(JavaFileManager files, Map<String, ByteArrayOutputStream> classes) {
      super(files);
      this.classes = classes;
    }

    @Override
    public JavaFileObject getJavaFileForOutput(Location location, String name, JavaFileObject.Kind kind, FileObject sibling) {
      return new SimpleJavaFileObject(URI.create("bytes:///" + name.replace('.', '/') + kind.extension), kind) {
        @Override
        public OutputStream openOutputStream() {
          var code = new ByteArrayOutputStream();
          classes.put(name, code);
          return code;
        }
      };
    }
  }

  // ---- A new one

  /**
   * Writes a file to begin with, in a folder of its own. It starts YARS for a moment to learn the names of the sensors.
   *
   * @param robot the YARS file; it stays where it is
   * @param yars the program, or empty for the last one that worked
   */
  public Path begin(String name, Path robot, String yars) throws IOException {
    if (!name.matches("[A-Z][A-Za-z0-9]*")) {
      throw new IllegalArgumentException("The name must begin with a capital letter and have only letters and numbers, like Avoid");
    }
    Path file = folder.resolve(name.toLowerCase(Locale.ROOT)).resolve(name + ENDING);
    if (Files.exists(file)) {
      throw new IllegalArgumentException("There already is " + file);
    }
    String program = yars.isBlank() ? Home.yars() : yars;
    if (program.isBlank()) {
      throw new IllegalArgumentException("Where is the program yars? It is only needed the first time");
    }
    Path from = robot.toAbsolutePath().normalize();
    String text;
    try (var one = new Yars(new Values(Yars.PARAMETERS, Map.of("executable", program, "configuration", from.toString())))) {
      text = starter(name, from, one.everything(), one.spec().motors(), one.stepsPerSecond());
    }
    Home.rememberYars(program);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
    return file;
  }

  static String starter(String name, Path robot, List<Channel> sensors, List<Channel> motors, double stepsPerSecond) {
    return """
        /*
         * Sensors: %s
         *
         * Motors: %s
         *
         * %s steps per second. "no limits": the network does not see it by itself, see input(...).
         */
        class %s extends Experiment {
          %s() {
            robot("%s");
            seconds(30);
            parameters("weight", 1); // p[0], p[1] and so on. Any number of names and values
          }

          Sensor first = sensor("%s");
          double sum;

          /** After every step. p has the values of the parameters, in the same order. */
          protected void step(double[] p) {
            sum += p[0] * first.now();
          }

          /** At the end of the trial. More is better. */
          protected double score(double[] p) {
            return sum / steps();
          }
        }
        """
        .formatted(
            list(sensors), list(motors), stepsPerSecond, name, name, robot.toString().replace("\\", "\\\\"), sensors.getFirst().name());
  }

  private static String list(List<Channel> channels) {
    return channels.stream()
        .map(c -> "\n *   " + c.name() + (Setup.withoutLimits(c) ? "  (no limits)" : "  " + c.min() + " to " + c.max()))
        .collect(Collectors.joining());
  }
}
