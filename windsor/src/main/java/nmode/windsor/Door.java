package nmode.windsor;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;

/**
 * Lets other programs of the same person use the window, for example {@code nmode mcp}. They write one JSON object per
 * line, {@code {"do": "pause", "with": {}}}, and get one line back: {@code {"done": ...}} or {@code {"problem": "..."}}.
 *
 * <p>It is a socket in the file system in a folder that only this person can open, so nothing can be reached over a
 * network.
 */
final class Door implements AutoCloseable {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final int LONGEST = 1_000_000;
  /** Seconds. Simulators may have to start. */
  private static final long PATIENCE = 90;

  private final ServerSocketChannel server;
  private final Path path;
  private final BiFunction<String, JsonNode, CompletableFuture<ObjectNode>> commands;

  /**
   * @param commands does something and gives the answer. Called from threads of its own
   * @throws IOException also if another window is already there
   */
  Door(Path path, BiFunction<String, JsonNode, CompletableFuture<ObjectNode>> commands) throws IOException {
    this.path = path;
    this.commands = commands;
    Path folder = path.toAbsolutePath().getParent();
    if (!Files.isDirectory(folder)) {
      Files.createDirectories(folder.getParent());
      Files.createDirectory(folder, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
    }
    if (Files.exists(path)) {
      if (answers(path)) {
        throw new IOException("Another window of NMODE is open, and Claude controls that one");
      }
      Files.delete(path); // From a window that crashed.
    }
    server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
    try {
      server.bind(UnixDomainSocketAddress.of(path));
      Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
    } catch (IOException | RuntimeException e) {
      server.close();
      throw e;
    }
    Thread.ofPlatform().daemon().name("door").start(this::listen);
  }

  private static boolean answers(Path path) {
    try (var there = SocketChannel.open(UnixDomainSocketAddress.of(path))) {
      return there.isConnected();
    } catch (IOException e) {
      return false;
    }
  }

  private void listen() {
    while (server.isOpen()) {
      try {
        SocketChannel visitor = server.accept();
        Thread.ofVirtual().name("visitor").start(() -> talk(visitor));
      } catch (IOException e) {
        // Closed, or a visitor that has already gone.
      }
    }
  }

  private void talk(SocketChannel visitor) {
    try (visitor;
        var in = new BufferedReader(Channels.newReader(visitor, StandardCharsets.UTF_8))) {
      for (String line = in.readLine(); line != null && line.length() < LONGEST; line = in.readLine()) {
        byte[] answer = (JSON.writeValueAsString(answer(line)) + "\n").getBytes(StandardCharsets.UTF_8);
        for (var rest = ByteBuffer.wrap(answer); rest.hasRemaining(); ) {
          visitor.write(rest);
        }
      }
    } catch (IOException e) {
      // The visitor has gone.
    }
  }

  private ObjectNode answer(String line) {
    try {
      JsonNode asked = JSON.readTree(line);
      JsonNode with = asked.path("with");
      ObjectNode done =
          commands.apply(asked.path("do").asText(), with.isObject() ? with : JSON.createObjectNode())
              .get(PATIENCE, TimeUnit.SECONDS);
      return JSON.createObjectNode().set("done", done);
    } catch (JsonProcessingException e) {
      return problem("This is not JSON");
    } catch (TimeoutException e) {
      return problem("The window has not finished this within " + PATIENCE + " s. It may still happen");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return problem("The window is closing");
    } catch (ExecutionException | RuntimeException e) {
      Throwable cause = e;
      while ((cause instanceof ExecutionException || cause instanceof CompletionException) && cause.getCause() != null) {
        cause = cause.getCause();
      }
      return problem(Words.problem(cause));
    }
  }

  private static ObjectNode problem(String text) {
    return JSON.createObjectNode().put("problem", text);
  }

  @Override
  public void close() {
    try {
      server.close();
      Files.deleteIfExists(path);
    } catch (IOException e) {
      // The next window removes it.
    }
  }
}
