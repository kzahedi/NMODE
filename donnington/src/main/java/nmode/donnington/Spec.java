package nmode.donnington;

import java.util.List;

/** The sensors and motors of a simulator, in the order of the network's inputs and outputs. */
public record Spec(List<Channel> sensors, List<Channel> motors) {
  public Spec {
    sensors = List.copyOf(sensors);
    motors = List.copyOf(motors);
  }
}
