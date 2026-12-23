package nmode.donnington;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One running YARS. Reads its output, because only there it says at which port it waits. */
final class YarsProcess implements AutoCloseable {
  private static final Pattern PORT = Pattern.compile("--> port (\\d+) opened");
  private static final int ENDED = -1;
  private static final int KEPT_LINES = 10;

  private final Process process;
  private final Thread killer;
  private final BlockingQueue<Integer> ports = new LinkedBlockingQueue<>();
  private final ArrayDeque<String> lastLines = new ArrayDeque<>();

  YarsProcess(Path executable, Path configuration, boolean window) throws IOException {
    var command = new ArrayList<>(List.of(executable.toString(), "--xml", configuration.toString()));
    if (!window) {
      command.add("--nogui");
    }
    var builder = new ProcessBuilder(command).redirectErrorStream(true);
    // YARS looks for its controllers in the folder lib below the working directory: build/bin/yars, build/lib.
    Path bin = executable.getParent();
    if (bin.getParent() != null && Files.isDirectory(bin.resolveSibling("lib"))) {
      builder.directory(bin.getParent().toFile());
    } else {
      builder.directory(configuration.getParent().toFile());
    }
    process = builder.start();
    // A YARS that has lost its client can run forever, so it must not outlive this program.
    killer = new Thread(process::destroyForcibly);
    Runtime.getRuntime().addShutdownHook(killer);
    Thread.ofPlatform().daemon().name("YARS output").start(this::readOutput);
  }

  private void readOutput() {
    try (BufferedReader reader = process.inputReader()) {
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        synchronized (lastLines) {
          lastLines.add(line);
          if (lastLines.size() > KEPT_LINES) {
            lastLines.remove();
          }
        }
        Matcher port = PORT.matcher(line);
        if (port.find()) {
          ports.add(Integer.parseInt(port.group(1)));
        }
      }
    } catch (IOException e) {
      // The process was stopped.
    }
    ports.add(ENDED);
  }

  /** Waits until YARS opens a port. After every reset it is another one. */
  int nextPort(Duration timeout) throws IOException {
    Integer port;
    try {
      port = ports.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("Interrupted while waiting for YARS", e);
    }
    if (port == null) {
      throw new IOException("YARS did not open a port within " + timeout.toMillis() + " ms");
    }
    if (port == ENDED) {
      throw new IOException("YARS has ended");
    }
    return port;
  }

  /** The end of what YARS has printed, for error messages. */
  String lastLines() {
    synchronized (lastLines) {
      return String.join("\n", lastLines);
    }
  }

  long pid() {
    return process.pid();
  }

  /** Gives YARS time to end by itself, then stops it. */
  @Override
  public void close() {
    try {
      if (!process.waitFor(2, TimeUnit.SECONDS)) {
        process.destroy();
        process.waitFor(1, TimeUnit.SECONDS);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    kill();
  }

  void kill() {
    process.destroyForcibly();
    try {
      Runtime.getRuntime().removeShutdownHook(killer);
    } catch (IllegalStateException e) {
      // The program is ending, and the hook does its work.
    }
  }
}
