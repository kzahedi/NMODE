package nmode.donnington;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Stands in for YARS in the tests, as a program of its own. Follows contrib/controller/TCPIP.cpp and the main loop of
 * YARS 0.14, with their peculiarities: repeated text in the configuration, a new port after every reset while the old
 * one stays open, a reset that takes effect only one physics step after the controller asked for it, and motors that
 * keep their last values over a reset.
 *
 * <p>The robot is a point that its two motors move. The configuration file is a list of settings:
 *
 * <ul>
 *   <li>ratio: physics steps per step of the controller
 *   <li>crashAt, hangAt, breakAt: the controller step of the whole run in which YARS ends, stops answering or sends NaN
 *   <li>startFails: ends at once
 *   <li>stubborn: ignores QUIT
 * </ul>
 */
final class FakeYars {
  private final List<ServerSocket> neverClosed = new ArrayList<>();
  private final Properties settings = new Properties();
  private Socket socket;
  private DataInputStream in;
  private boolean reset;
  private boolean quit;
  private int updates;
  private double x = 2.25;
  private double y;
  private double[] motors = {0, 0};

  public static void main(String[] args) throws Exception {
    var fake = new FakeYars();
    for (int i = 0; i < args.length; i++) {
      if (args[i].equals("--xml")) {
        try (var reader = Files.newBufferedReader(Path.of(args[i + 1]))) {
          fake.settings.load(reader);
        }
      }
    }
    fake.run();
  }

  private int setting(String name, int standard) {
    return Integer.parseInt(settings.getProperty(name, "" + standard));
  }

  private void run() throws Exception {
    if (settings.containsKey("startFails")) {
      System.err.println("Cannot read this file");
      System.exit(255);
    }
    int ratio = setting("ratio", 10);
    accept();
    for (int step = 1; ; step++) {
      boolean resetNow = reset;
      boolean quitNow = quit;
      x += 0.001 * motors[0];
      y += 0.001 * motors[1];
      if (step % ratio == 0) {
        reset = false;
        quit = false;
        update();
      }
      if (quitNow) {
        System.exit(0);
      }
      if (resetNow) {
        // The reset takes the place of a step.
        step++;
        reset = false;
        x = 2.25;
        y = 0;
        System.out.println("***** TCPIP::close called");
        socket.close();
        accept();
      }
    }
  }

  private void accept() throws IOException {
    ServerSocket server = null;
    for (int port = setting("port", 9500); server == null; port++) {
      try {
        // Like YARS, which does not share ports.
        server = new ServerSocket();
        server.setReuseAddress(false);
        server.bind(new InetSocketAddress(port), 1);
      } catch (BindException e) {
        // Taken, so the next one.
        server.close();
        server = null;
      }
    }
    neverClosed.add(server);
    System.out.println("  --> port " + server.getLocalPort() + " opened");
    socket = server.accept();
    socket.setTcpNoDelay(true);
    in = new DataInputStream(socket.getInputStream());
    System.out.println("opened port " + server.getLocalPort());
  }

  private void update() throws Exception {
    updates++;
    if (updates == setting("crashAt", 0)) {
      System.err.println("Assertion failed: the hinge is broken");
      System.exit(134);
    }
    if (updates == setting("hangAt", 0)) {
      Thread.sleep(60_000);
    }
    while (true) {
      String command = receiveText();
      switch (command) {
        case "CONFIGURATION" -> sendConfiguration();
        case "SENSORS" -> send(sensors());
        case "RESET" -> reset = true;
        case "ACTUATORS" -> {
          double[] values = receiveValues();
          if (!reset) {
            motors = values;
          }
          return;
        }
        case "QUIT" -> {
          if (settings.containsKey("stubborn")) {
            Thread.sleep(60_000);
          }
          quit = true;
          return;
        }
        default -> {
          System.err.println("TCPIP controller::update: unknown command \"" + command + "\"");
          System.exit(255);
        }
      }
    }
  }

  /** Distance to a wall at x = 3, from -1 near to 1 far; speed of the left motor; position. */
  private double[] sensors() {
    double broken = updates == setting("breakAt", 0) ? Double.NaN : 0;
    return new double[] {Math.clamp(2 * (3 - x) - 1, -1, 1), motors[0] + broken, x, y, 0.5};
  }

  private void sendConfiguration() throws IOException {
    for (String line :
        List.of(
            "BEGIN CONFIGURATION",
            "BEGIN DATA TYPES",
            "INTEGER 4 bytes, little endian",
            "DOUBLE 8 bytes, little endian",
            "END DATA TYPES",
            "BEGIN ROBOT DATA",
            "NAME TCP/IP communication",
            "BEGIN SENSOR",
            "NAME front",
            "DIMENSION 1",
            "DIMENSION 1INTERNAL DOMAIN 0 0.5",
            "EXTERNAL DOMAIN 1 -1",
            "END SENSOR",
            "BEGIN SENSOR",
            "NAME left wheel",
            "DIMENSION 1",
            "DIMENSION 1INTERNAL DOMAIN -10 10",
            "EXTERNAL DOMAIN -1 1",
            "END SENSOR",
            "BEGIN SENSOR",
            "NAME body position",
            "DIMENSION 2",
            "DIMENSION 2INTERNAL DOMAIN -100000 100000",
            "EXTERNAL DOMAIN -100000 100000",
            "EXTERNAL DOMAIN -100000 100000INTERNAL DOMAIN -100000 100000",
            "EXTERNAL DOMAIN -100000 100000",
            "END SENSOR",
            "BEGIN SENSOR",
            "NAME muscle",
            "DIMENSION 1",
            "NAME Force",
            "NAME ForceINTERNAL DOMAIN 0 5",
            "EXTERNAL DOMAIN 0 5",
            "END SENSOR",
            "BEGIN ACTUATOR",
            "NAME drive",
            "DIMENSION 2",
            "INTERNAL DOMAIN -10 10",
            "EXTERNAL DOMAIN -1 1",
            "INTERNAL DOMAIN -10 10",
            "EXTERNAL DOMAIN -2 2",
            "END ACTUATOR",
            "END ROBOT DATA",
            "END CONFIGURATION")) {
      byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
      socket.getOutputStream().write(buffer(5 + bytes.length).put((byte) 's').putInt(bytes.length).put(bytes).array());
    }
  }

  private void send(double[] values) throws IOException {
    ByteBuffer message = buffer(5 + 8 * values.length).put((byte) 'D').putInt(values.length);
    for (double value : values) {
      message.putDouble(value);
    }
    socket.getOutputStream().write(message.array());
  }

  private String receiveText() throws IOException {
    return new String(in.readNBytes(receiveLength('s')), StandardCharsets.UTF_8);
  }

  private double[] receiveValues() throws IOException {
    double[] values = new double[receiveLength('D')];
    ByteBuffer bytes = ByteBuffer.wrap(in.readNBytes(8 * values.length)).order(ByteOrder.LITTLE_ENDIAN);
    for (int i = 0; i < values.length; i++) {
      values[i] = bytes.getDouble();
    }
    return values;
  }

  private int receiveLength(char type) throws IOException {
    int received = in.read();
    if (received != type) {
      System.err.println("Socket communication error. Awaited " + type + " but received " + received);
      System.exit(255);
    }
    return ByteBuffer.wrap(in.readNBytes(4)).order(ByteOrder.LITTLE_ENDIAN).getInt();
  }

  private static ByteBuffer buffer(int size) {
    return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
  }
}
