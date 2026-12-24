/** A small vehicle, like the robot Khepera, that should drive fast and straight and not come near a wall. */
class Avoid extends Experiment {
  List<Sensor> eyes = sensors("(left|right) [123]");
  Sensor left = sensor("left wheel hinge sensor"), right = sensor("right wheel hinge sensor");
  double sum, fast, close;

  Avoid() {
    robot("vehicle.json");
    seconds(30);
    parameters(
        "speed", 1.0, "Points for driving fast",
        "turning", 0.5, "Points lost in curves",
        "nearest", 0.5, "Points lost close to a wall");
    behaviour("Speed", 0, 1, () -> fast / steps());
    behaviour("Close to walls", 0, 1, () -> close / steps());
  }

  protected void step(double[] p) {
    double nearest = eyes.stream().mapToDouble(e -> (e.now() + 1) / 2).max().orElse(0);
    double speed = max(0, (left.now() + right.now()) / 2);
    fast += speed;
    close += nearest;
    sum += p[0] * speed - p[1] * abs(left.now() - right.now()) / 2 - p[2] * nearest;
  }

  protected double score(double[] p) {
    return 100 * sum / steps();
  }
}
