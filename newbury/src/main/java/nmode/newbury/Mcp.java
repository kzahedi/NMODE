package nmode.newbury;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import nmode.wallingford.WindowSocket;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code nmode mcp}: lets an assistant like Claude use the window, by the Model Context Protocol on standard input and
 * output. It only passes on what is asked, so the window can be opened and closed at any time.
 */
final class Mcp {
  private static final ObjectMapper JSON = new ObjectMapper();
  /** The newest one first. */
  private static final List<String> VERSIONS = List.of("2025-06-18", "2025-03-26", "2024-11-05");

  private final Path window;
  private final JsonNode about;

  Mcp(Path window) throws IOException {
    this.window = window;
    try (InputStream in = Mcp.class.getResourceAsStream("mcp.json")) {
      if (in == null) {
        throw new FileNotFoundException("The program lacks its file mcp.json");
      }
      about = JSON.readTree(in);
    }
  }

  static void serve(List<String> args) throws IOException {
    new Arguments(args, List.of()).end();
    new Mcp(WindowSocket.path()).serve(System.in, System.out);
  }

  /** Until the input ends. */
  void serve(InputStream in, OutputStream out) throws IOException {
    var lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    for (String line = lines.readLine(); line != null; line = lines.readLine()) {
      if (line.isBlank()) {
        continue;
      }
      ObjectNode answer = answer(line);
      if (answer != null) {
        out.write((JSON.writeValueAsString(answer) + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
      }
    }
  }

  /** Null if none is expected. */
  private ObjectNode answer(String line) {
    JsonNode message;
    try {
      message = JSON.readTree(line);
    } catch (JsonProcessingException e) {
      return error(null, -32700, "This is not JSON");
    }
    if (!message.isObject() || !message.path("method").isTextual()) {
      return message.has("result") || message.has("error") ? null : error(message.get("id"), -32600, "Not a request");
    }
    JsonNode id = message.get("id");
    if (id == null) {
      return null; // A notification.
    }
    JsonNode with = message.path("params");
    return switch (message.get("method").asText()) {
      case "initialize" -> result(id, hello(with.path("protocolVersion").asText()));
      case "ping" -> result(id, JSON.createObjectNode());
      case "tools/list" -> result(id, JSON.createObjectNode().set("tools", about.get("tools")));
      case "tools/call" -> known(with.path("name").asText())
          ? result(id, call(with.path("name").asText(), with.path("arguments")))
          : error(id, -32602, "Unknown tool " + with.path("name").asText());
      default -> error(id, -32601, "Unknown method " + message.get("method").asText());
    };
  }

  private boolean known(String tool) {
    for (JsonNode each : about.get("tools")) {
      if (each.path("name").asText().equals(tool)) {
        return true;
      }
    }
    return false;
  }

  private ObjectNode hello(String wanted) {
    ObjectNode hello = JSON.createObjectNode();
    hello.put("protocolVersion", VERSIONS.contains(wanted) ? wanted : VERSIONS.getFirst());
    hello.putObject("capabilities").putObject("tools");
    hello.putObject("serverInfo").put("name", "nmode").put("version", "2.0.0");
    return hello.put("instructions", about.get("instructions").asText());
  }

  private ObjectNode call(String tool, JsonNode with) {
    ObjectNode result = JSON.createObjectNode();
    ArrayNode content = result.putArray("content");
    JsonNode answer;
    try {
      answer = ask(tool, with);
    } catch (IOException e) {
      content.addObject().put("type", "text").put(
          "text", "The window of NMODE is not open, or it is an older version. Please open it and try again");
      return result.put("isError", true);
    }
    JsonNode done = answer.get("done");
    if (done == null) {
      content.addObject().put("type", "text").put("text", answer.path("problem").asText("The window gave no answer"));
      return result.put("isError", true);
    }
    if (done.has("png")) {
      content.addObject().put("type", "image").put("data", done.get("png").asText()).put("mimeType", "image/png");
    } else {
      content.addObject().put("type", "text").put("text", done.toString());
    }
    return result.put("isError", false);
  }

  private JsonNode ask(String what, JsonNode with) throws IOException {
    try (var channel = SocketChannel.open(UnixDomainSocketAddress.of(window));
        var in = new BufferedReader(Channels.newReader(channel, StandardCharsets.UTF_8))) {
      ObjectNode question = JSON.createObjectNode().put("do", what);
      question.set("with", with.isObject() ? with : JSON.createObjectNode());
      byte[] line = (JSON.writeValueAsString(question) + "\n").getBytes(StandardCharsets.UTF_8);
      for (var rest = ByteBuffer.wrap(line); rest.hasRemaining(); ) {
        channel.write(rest);
      }
      String answer = in.readLine();
      if (answer == null) {
        throw new IOException("The window has closed");
      }
      return JSON.readTree(answer);
    }
  }

  private static ObjectNode result(JsonNode id, ObjectNode result) {
    ObjectNode answer = JSON.createObjectNode().put("jsonrpc", "2.0");
    answer.set("id", id);
    answer.set("result", result);
    return answer;
  }

  private static ObjectNode error(JsonNode id, int code, String message) {
    ObjectNode answer = JSON.createObjectNode().put("jsonrpc", "2.0");
    answer.set("id", id);
    answer.putObject("error").put("code", code).put("message", message);
    return answer;
  }
}
