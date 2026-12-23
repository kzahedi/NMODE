package nmode.newbury;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ServerSocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class McpTest {
  private static final ObjectMapper JSON = new ObjectMapper();

  private static List<JsonNode> talk(Path window, String... lines) throws IOException {
    var out = new ByteArrayOutputStream();
    new Mcp(window).serve(
        new ByteArrayInputStream(String.join("\n", lines).getBytes(StandardCharsets.UTF_8)), out);
    var answers = new ArrayList<JsonNode>();
    for (String line : out.toString(StandardCharsets.UTF_8).lines().toList()) {
      answers.add(JSON.readTree(line));
    }
    return answers;
  }

  private static String call(int id, String tool, String with) {
    return "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"tools/call\",\"params\":{\"name\":\"" + tool
        + "\",\"arguments\":" + with + "}}";
  }

  @Test
  void introducesItselfAlsoWithoutAWindow() throws Exception {
    List<JsonNode> all =
        talk(
            Path.of("/tmp/nobody-is-here"),
            "{\"jsonrpc\":\"2.0\",\"id\":0,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\"}}",
            "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
            "{\"jsonrpc\":\"2.0\",\"id\":\"a\",\"method\":\"tools/list\"}",
            call(2, "status", "{}"), call(3, "dance", "{}"), "nonsense",
            "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"resources/list\"}");
    assertEquals(6, all.size());
    assertEquals("2025-03-26", all.get(0).at("/result/protocolVersion").asText());
    assertTrue(all.get(0).at("/result/capabilities").has("tools"));
    assertEquals("a", all.get(1).get("id").asText());
    assertTrue(all.get(1).at("/result/tools").size() > 10);
    for (JsonNode tool : all.get(1).at("/result/tools")) {
      assertEquals("object", tool.at("/inputSchema/type").asText(), tool.toString());
      assertFalse(tool.get("description").asText().isBlank());
    }
    assertTrue(all.get(2).at("/result/isError").asBoolean());
    assertTrue(all.get(2).at("/result/content/0/text").asText().contains("not open"));
    assertEquals(-32602, all.get(3).at("/error/code").asInt());
    assertEquals(-32700, all.get(4).at("/error/code").asInt());
    assertEquals(-32601, all.get(5).at("/error/code").asInt());
  }

  @Test
  void passesOnWhatTheWindowAnswers() throws Exception {
    Path folder = Files.createTempDirectory(Path.of("/tmp"), "nmode");
    Path socket = folder.resolve("s");
    var heard = new ArrayList<String>();
    List<String> answers = List.of("{\"done\":{\"a\":1}}", "{\"problem\":\"no\"}", "{\"done\":{\"png\":\"QUJD\"}}");
    try (var server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
      server.bind(UnixDomainSocketAddress.of(socket));
      Thread window =
          Thread.ofVirtual().start(
              () -> {
                for (String answer : answers) {
                  try (var visitor = server.accept();
                      var in = new BufferedReader(Channels.newReader(visitor, StandardCharsets.UTF_8))) {
                    heard.add(in.readLine());
                    visitor.write(ByteBuffer.wrap((answer + "\n").getBytes(StandardCharsets.UTF_8)));
                  } catch (IOException e) {
                    throw new IllegalStateException(e);
                  }
                }
              });
      List<JsonNode> all =
          talk(socket, call(1, "pause", "{\"run\":\"x\"}"), call(2, "stop", "{}"), call(3, "picture", "{}"));
      window.join();
      assertEquals("{\"do\":\"pause\",\"with\":{\"run\":\"x\"}}", heard.getFirst());
      assertEquals("{\"a\":1}", all.get(0).at("/result/content/0/text").asText());
      assertFalse(all.get(0).at("/result/isError").asBoolean());
      assertTrue(all.get(1).at("/result/isError").asBoolean());
      assertEquals("no", all.get(1).at("/result/content/0/text").asText());
      assertEquals("image", all.get(2).at("/result/content/0/type").asText());
    } finally {
      Files.deleteIfExists(socket);
      Files.delete(folder);
    }
  }
}
