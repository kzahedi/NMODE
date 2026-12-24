/** An arm with two fingers that should take a cube and lift it. */
class Grasp extends Experiment {
  Sensor cubeY = sensor("cube position 2"), cubeZ = sensor("cube position 3");
  Sensor handY = sensor("hand position 2"), handZ = sensor("hand position 3");
  List<Sensor> fingers = sensors("* finger contact");
  double close, held, lift;

  Grasp() {
    robot("arm.json");
    seconds(20);
    parameters(
        "close", 1, "Points for a hand near the cube",
        "held", 2, "Points for both fingers on the cube",
        "lift", 50, "Points for each metre that the cube is lifted");
    // Positions have no limits, so the network gets where the cube is as seen from the hand.
    inputs("(shoulder|elbow|wrist|near finger|far finger) sensor", "* finger contact");
    input("cube ahead", -0.5, 0.5, () -> cubeY.now() - handY.now());
    input("cube below", -0.5, 0.5, () -> cubeZ.now() - handZ.now());
    behaviour("Held", 0, 1, () -> held / steps());
    behaviour("Lifted", 0, 0.2, () -> lift / steps());
  }

  protected void step(double[] p) {
    close += 1 / (1 + 10 * hypot(cubeY.now() - handY.now(), handZ.now() - 0.3 - cubeZ.now()));
    if (fingers.stream().allMatch(Sensor::on)) held++;
    lift += max(0, cubeZ.now() - 0.1);
  }

  protected double score(double[] p) {
    return (p[0] * close + p[1] * held + p[2] * lift) / steps();
  }
}
