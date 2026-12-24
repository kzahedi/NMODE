package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import nmode.donnington.Tasks;
import nmode.wallingford.RunFolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The window as another program sees it. One thread stands in for that of the window. */
class DoorTest {
  private static final ObjectMapper JSON = new ObjectMapper();

  @TempDir Path temp;
  /** The path of a socket must be short. */
  private Path socket;

  private final Lab lab = new Lab();
  private final ExecutorService window = Executors.newSingleThreadExecutor();
  private Session session;
  private Door door;

  @BeforeEach
  void open() throws Exception {
    socket = Files.createTempDirectory(Path.of("/tmp"), "nmode").resolve("in").resolve("s");
    session =
        CompletableFuture.supplyAsync(
            () -> new Session(temp, 2, name -> name.equals("lab") ? lab : Tasks.named(name), window), window).get();
    door = door();
    Files.writeString(temp.resolve("lab.json"), RunFolder.configText(lab.config(Map.of())));
  }

  private Door door() throws IOException {
    var commands = new Commands(session, () -> new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB));
    return new Door(
        socket,
        (what, with) -> CompletableFuture.supplyAsync(() -> commands.obey(what, with), window).thenCompose(a -> a));
  }

  @AfterEach
  void close() throws Exception {
    door.close();
    session.close();
    window.shutdown();
    assertTrue(window.awaitTermination(10, TimeUnit.SECONDS));
    Files.deleteIfExists(socket.getParent());
    Files.deleteIfExists(socket.getParent().getParent());
  }

  private JsonNode send(String line) throws IOException {
    try (var channel = SocketChannel.open(UnixDomainSocketAddress.of(socket));
        var in = new BufferedReader(Channels.newReader(channel, StandardCharsets.UTF_8))) {
      channel.write(ByteBuffer.wrap((line + "\n").getBytes(StandardCharsets.UTF_8)));
      return JSON.readTree(in.readLine());
    }
  }

  private JsonNode done(String what, String with) throws IOException {
    JsonNode answer = send("{\"do\":\"" + what + "\",\"with\":" + with + "}");
    assertTrue(answer.has("done"), answer.toString());
    return answer.get("done");
  }

  private String problem(String what, String with) throws IOException {
    JsonNode answer = send("{\"do\":\"" + what + "\",\"with\":" + with + "}");
    assertTrue(answer.has("problem"), answer.toString());
    return answer.get("problem").asText();
  }

  private void untilState(String run, String state) throws Exception {
    Lab.until(
        run + " is " + state,
        () -> {
          try {
            for (JsonNode one : done("status", "{}").get("runs")) {
              if (one.get("run").asText().equals(run)) {
                return one.get("state").asText().equals(state);
              }
            }
            return false;
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
  }

  @Test
  void aWholeRunIsControlledFromOutside() throws Exception {
    String made =
        done("new_run", "{\"config\":\"" + temp.resolve("lab.json") + "\",\"name\":\"first\",\"generations\":5,"
            + "\"settings\":{\"populationSize\":20,\"steps\":9}}").get("run").asText();
    assertEquals("first", made);
    untilState("first", "paused");
    JsonNode info = done("run_info", "{\"generations\":3,\"best\":2}");
    assertEquals(5, info.get("generation").asInt());
    assertEquals(3, info.get("generations").size());
    assertEquals(2, info.get("bestAverages").size());
    assertTrue(info.at("/bestAverages/0/generationsTested").asInt() >= 4);

    JsonNode changed = done("change_settings", "{\"settings\":{\"steps\":12,\"weightStep\":0.05}}").get("changed");
    assertEquals("9 -> 12", changed.get("steps").asText());
    done("continue", "{\"generations\":2}");
    untilState("first", "paused");
    assertEquals(7, session.run().history().generations());
    assertEquals("12", session.run().config().taskAt(6).text("steps"));
    assertEquals("9", session.run().config().taskAt(5).text("steps"));
    assertEquals("0.05", session.run().config().evolutionAt(6).text("weightStep"));

    Thread.sleep(1100); // So that the second is newer in the list, whose times are in seconds.
    // Another one like it has the settings of now and begins with the best network.
    done("new_run", "{\"like\":\"first\",\"beginWithBestOf\":\"first\",\"name\":\"second\",\"generations\":1}");
    assertEquals("12", session.run().config().taskSettings().text("steps"));
    assertTrue(session.run().config().network().start() != null);
    assertTrue(problem("new_run", "{\"like\":\"first\",\"name\":\"second\"}").contains("second"));

    done("save_network", "{\"run\":\"first\",\"file\":\"" + temp.resolve("best.json") + "\"}");
    assertTrue(Files.size(temp.resolve("best.json")) > 50);
    assertTrue(problem("save_network", "{\"run\":\"first\",\"file\":\"" + temp.resolve("best.json") + "\"}").contains("exists"));
    assertTrue(done("picture", "{}").get("png").asText().length() > 20);
    done("stop", "{\"run\":\"first\"}");
    untilState("first", "stopped");
  }

  @Test
  void theFormIsOnlyFilledIn() throws Exception {
    done("fill_form", "{\"config\":\"" + temp.resolve("lab.json") + "\",\"settings\":{\"steps\":33}}");
    assertEquals("33", session.template.get().taskSettings().text("steps"));
    assertTrue(done("status", "{}").get("newExperimentForm").asBoolean());
    assertEquals(0, done("status", "{}").get("runs").size());
  }

  @Test
  void mistakesAreExplained() throws Exception {
    assertTrue(send("dance").get("problem").asText().contains("JSON"));
    assertTrue(problem("dance", "{}").contains("dance"));
    assertTrue(problem("pause", "{}").contains("No run is selected"));
    assertTrue(problem("select_run", "{\"run\":\"nobody\"}").contains("nobody"));
    assertTrue(problem("new_run", "{}").contains("experiment, a name"));
    assertTrue(problem("open_run", "{\"folder\":\"here\"}").contains("full path"));
    String config = "\"config\":\"" + temp.resolve("lab.json") + "\"";
    assertTrue(problem("new_run", "{" + config + ",\"settings\":{\"stps\":3}}").contains("stps"));
    assertTrue(problem("new_run", "{" + config + ",\"settings\":{\"steps\":-3}}").contains("steps"));
    assertTrue(problem("new_run", "{" + config + ",\"name\":\"../away\"}").contains("../away"));
    assertTrue(problem("new_run", "{" + config + ",\"generations\":1.5}").contains("whole number"));
    assertEquals(0, done("status", "{}").get("runs").size());
  }

  @Test
  void listsTheExperimentsAndWhatIsWrongWithThem() throws Exception {
    session.experiments = new nmode.donnington.Experiments(temp.resolve("experiments"));
    assertEquals(0, done("experiments", "{}").get("experiments").size());
    Files.createDirectories(temp.resolve("experiments/good"));
    String good = "class Good extends Experiment { Good() { robot(\"r.json\"); parameters(\"speed\", 2); }\n"
        + "protected void step(double[] p) {}\nprotected double score(double[] p) { return p[0]; } }";
    Files.writeString(temp.resolve("experiments/good/Good.java"), good);
    Files.writeString(temp.resolve("experiments/Bad.java"), "class Bad extends Experiment {\n  int x = ;\n}");
    JsonNode all = done("experiments", "{}").get("experiments");
    assertEquals("Bad", all.at("/0/experiment").asText());
    assertTrue(all.at("/0/problem").asText().startsWith("Bad.java, line 2: "), all.toString());
    assertEquals("Good", all.at("/1/experiment").asText());
    assertEquals("speed", all.at("/1/settings/0/name").asText(), all.toString());
    done("fill_form", "{\"experiment\":\"Good\",\"settings\":{\"speed\":5}}");
    assertEquals("5", session.template.get().taskSettings().text("speed"));
    assertEquals("0.0", session.template.get().evolution().text("neuronCost"));
    assertTrue(problem("fill_form", "{\"experiment\":\"Gone\"}").contains("Good"));
  }

  @Test
  void onlyThisPersonAndOnlyOneWindow() throws Exception {
    assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(socket.getParent())));
    assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(socket)));
    assertTrue(assertThrows(IOException.class, this::door).getMessage().contains("Another window"));
    done("status", "{}"); // Still the first one.
    door.close();
    assertFalse(Files.exists(socket));
    Files.createFile(socket); // As after a crash.
    door = door();
    done("status", "{}");
  }
}
