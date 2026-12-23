package nmode.donnington;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Talks to the controller "TCPIP" of YARS (contrib/controller/TCPIP.cpp there).
 *
 * <p>Every message is a letter for its type, then the content, with the lowest byte first: {@code s} for a text (length
 * and bytes) and {@code D} for a list of doubles (count and values). The client sends commands as texts: CONFIGURATION
 * and SENSORS are answered; ACTUATORS is followed by the values and lets YARS go on to the next step of the controller.
 * YARS waits for that, so nothing is lost if the client is slow.
 */
public final class YarsClient implements AutoCloseable {
  private static final int LONGEST_MESSAGE = 1_000_000;

  private final Socket socket;
  private final DataInputStream in;
  private final DataOutputStream out;

  /** The robot as YARS describes it. The ranges are those of the values that go over the connection. */
  public record Robot(List<Channel> sensors, List<Channel> actuators) {}

  /** Connects to YARS on this machine. The timeout also counts for every answer. */
  public YarsClient(int port, Duration timeout) throws IOException {
    int millis = Math.toIntExact(timeout.toMillis());
    socket = connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), millis);
    socket.setTcpNoDelay(true);
    socket.setSoTimeout(millis);
    in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
    out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
  }

  /** YARS prints its port shortly before it listens, so the first try can come too early. */
  private static Socket connect(InetSocketAddress address, int millis) throws IOException {
    long end = System.nanoTime() + millis * 1_000_000L;
    while (true) {
      var socket = new Socket();
      try {
        socket.connect(address, millis);
        return socket;
      } catch (IOException e) {
        socket.close();
        if (!(e instanceof ConnectException) || System.nanoTime() > end) {
          throw e;
        }
      }
      try {
        Thread.sleep(5);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IOException("Interrupted while connecting", e);
      }
    }
  }

  public Robot robot() throws IOException {
    send("CONFIGURATION");
    out.flush();
    var sensors = new ArrayList<Channel>();
    var actuators = new ArrayList<Channel>();
    expect("BEGIN CONFIGURATION");
    while (true) {
      switch (receiveText()) {
        case "BEGIN SENSOR" -> receiveChannels("END SENSOR", sensors);
        case "BEGIN ACTUATOR" -> receiveChannels("END ACTUATOR", actuators);
        case "END CONFIGURATION" -> {
          return new Robot(List.copyOf(sensors), List.copyOf(actuators));
        }
        default -> {}
      }
    }
  }

  /**
   * One sensor or actuator with one or more values. YARS puts what it has sent before in front of "INTERNAL DOMAIN", so
   * lines with that text say nothing new; the internal range is not needed.
   */
  private void receiveChannels(String end, List<Channel> channels) throws IOException {
    String name = null;
    String part = null;
    int dimension = 1;
    int number = 0;
    for (String line = receiveText(); !line.equals(end); line = receiveText()) {
      if (line.contains("INTERNAL DOMAIN")) {
        continue;
      }
      if (line.startsWith("NAME ")) {
        if (name == null) {
          name = line.substring(5).strip();
        } else {
          part = line.substring(5).strip();
        }
      } else if (line.startsWith("DIMENSION ")) {
        dimension = Integer.parseInt(line.substring(10).strip());
      } else if (line.startsWith("EXTERNAL DOMAIN ")) {
        String[] range = line.substring(16).strip().split(" ");
        number++;
        String full = part != null ? name + " " + part : dimension > 1 ? name + " " + number : name;
        channels.add(channel(full, Double.parseDouble(range[0]), Double.parseDouble(range[1])));
        part = null;
      }
    }
  }

  /** A range can be upside down in YARS, which only says how it maps its own values. */
  private static Channel channel(String name, double a, double b) {
    boolean usable = Double.isFinite(a) && Double.isFinite(b) && a != b;
    return usable ? new Channel(name, Math.min(a, b), Math.max(a, b)) : new Channel(name, -1, 1);
  }

  /** The present values of all sensors. */
  public double[] sensors() throws IOException {
    send("SENSORS");
    out.flush();
    return receiveValues();
  }

  /** Sets the actuators, lets YARS run to the next step of the controller and returns the sensors there. */
  public double[] step(double[] actuators) throws IOException {
    send("ACTUATORS");
    send(actuators);
    return sensors();
  }

  /**
   * Asks for a new start. YARS then closes this connection and waits for a new one at another port. It takes the reset
   * only after a list of values for the actuators, and if the controller runs in every step of the physics, only after
   * a second one.
   *
   * <p>The robot starts with the last values of the actuators from before the reset; those that come with the reset are
   * ignored. So they are set to 0 in a step of their own first. Otherwise a trial would depend on the one before.
   */
  public void reset(int actuators) throws IOException {
    double[] zeros = new double[actuators];
    send("ACTUATORS");
    send(zeros);
    send("RESET");
    send("ACTUATORS");
    send(zeros);
    send("ACTUATORS");
    send(zeros);
    out.flush();
  }

  /** Asks YARS to end. Twice, for the same reason. */
  public void quit() throws IOException {
    send("QUIT");
    send("QUIT");
    out.flush();
  }

  private void send(String text) throws IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    out.writeByte('s');
    out.writeInt(Integer.reverseBytes(bytes.length));
    out.write(bytes);
  }

  private void send(double[] values) throws IOException {
    out.writeByte('D');
    out.writeInt(Integer.reverseBytes(values.length));
    for (double value : values) {
      out.writeLong(Long.reverseBytes(Double.doubleToLongBits(value)));
    }
  }

  private void expect(String text) throws IOException {
    String received = receiveText();
    if (!received.equals(text)) {
      throw new IOException("Expected \"%s\", not \"%s\"".formatted(text, received));
    }
  }

  private String receiveText() throws IOException {
    return new String(in.readNBytes(receiveLength('s')), StandardCharsets.UTF_8);
  }

  private double[] receiveValues() throws IOException {
    double[] values = new double[receiveLength('D')];
    for (int i = 0; i < values.length; i++) {
      values[i] = Double.longBitsToDouble(Long.reverseBytes(in.readLong()));
    }
    return values;
  }

  private int receiveLength(char type) throws IOException {
    int received = in.readUnsignedByte();
    if (received != type) {
      throw new IOException("Expected a message of type '%c', not %d".formatted(type, received));
    }
    int length = Integer.reverseBytes(in.readInt());
    if (length < 0 || length > LONGEST_MESSAGE) {
      throw new IOException("Impossible length of a message: " + length);
    }
    return length;
  }

  @Override
  public void close() {
    try {
      socket.close();
    } catch (IOException e) {
      // Nothing is lost: everything has been sent.
    }
  }
}
