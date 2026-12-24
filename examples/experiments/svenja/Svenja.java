/** An ant with six legs that should walk like one: evenly, calmly, with long steps, and not as fast as possible. */
class Svenja extends Experiment {
  Walk walk;
  List<Sensor> body = sensors("(head|main|rear) contact");
  Sensor pitch = sensor("xyz orientation main 1"), roll = sensor("xyz orientation main 2"), yaw = sensor("xyz orientation main 3");
  double touched, tilted;

  Svenja() {
    robot("svenja.json");
    seconds(16);
    double[] p =
        parameters(
            "cruise", 0.7, "Speed in m/s from which on more earns nothing",
            "stride", 1.0, "Length of a step in m from which on the full way counts",
            "natural", 0.7, "How much of the way depends on a natural walk, from 0 to 1",
            "touch", 0.005, "Points lost per step for each part of the body on the ground",
            "tilt", 0.0005, "Points lost per step for each degree above 25");

    // What the network sees: 24 joints and 6 feet. It does not know where it is.
    inputs("(sensor|contact binary) *");

    // Three networks for six legs: the left and the right one of a pair share theirs.
    modules("front *", "centre *", "rear *");

    walk =
        walk("xyz position main 2").sideways(sensor("xyz position main 1"), 0.5)
            .feet(sensors("contact binary *")).alternating().bounce(0.1)
            .joints(sensors("sensor *"))
            .height(sensor("xyz position main 3")).rhythm(true)
            .tilts(List.of(pitch, roll))
            .cruise(p[0]).stride(p[1]).naturalness(p[2])
            .patience(5);

    // The two axes of the picture of behaviours.
    behaviour("Feet on the ground", 0, 1, walk::onTheGround);
    behaviour("Steps per second", 0, 2, walk::stepRate);

    evolution("populationSize", 60);
    evolution("ways", 5); // Keeps the best of 5 x 5 kinds of walking, so that it does not end with the first that works.
    evolution("youth", 3);
    evolution("newcomers", 2);
  }

  protected void step(double[] p) {
    for (Sensor s : body) {
      if (s.on()) touched++;
    }
    tilted += max(0, abs(pitch.now()) - 25) + max(0, abs(roll.now()) - 25);
    if (abs(pitch.now()) > 60 || abs(roll.now()) > 60 || abs(yaw.now()) > 90 || walk.stuck()) stop();
  }

  protected double score(double[] p) {
    return walk.value() - p[3] * touched - p[4] * tilted;
  }
}
