/** A dog with stiff ankles that should get as far as it can without falling on its belly. */
class Dog extends Experiment {
  Sensor way = sensor("main body position 2"), height = sensor("main body position 3"), belly = sensor("main body contact sensor");
  double furthest, lost;

  Dog() {
    robot("dog.json");
    seconds(20);
    parameters("height", 0.01, "Points lost per step for each metre away from the standing height");
    modules("front *", "rear *");
    behaviour("Way", 0, 10, () -> furthest);
    measures("Front feet = average (front * contact sensor) 0..1");
  }

  protected void step(double[] p) {
    furthest = max(furthest, -way.now()); // It looks to where y becomes smaller.
    lost += abs(1.995 - height.now());
    if (belly.on()) stop();
  }

  protected double score(double[] p) {
    return furthest - p[0] * lost;
  }
}
