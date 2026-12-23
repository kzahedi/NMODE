package reference;

import Evolution.Pole.Pole;
import cholsey.Net;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Transferfunction;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.Random;

/** Single steps of the old pole simulator, and complete evaluations of small networks. */
public final class PolePhysics {
  static final int STEPS = 1000;
  static final int EVALUATIONS = 60;

  private PolePhysics() {}

  static void record(Path folder) throws IOException {
    recordSteps(folder.resolve("steps.csv"));
    recordEvaluations(folder.resolve("evaluations.csv"));
  }

  /** Independent single steps of 0.01 s from random states, some of them beyond the limits. */
  private static void recordSteps(Path file) throws IOException {
    var random = new Random(1);
    var pole = Old.pole(1);
    try (PrintWriter out =
        Csv.write(file, "x,angle,xSpeed,angleSpeed,force,xAfter,angleAfter,xSpeedAfter,angleSpeedAfter,failed")) {
      for (int i = 0; i < STEPS; i++) {
        double x = 4.9 * random.nextDouble() - 2.45;
        double angle = 0.54 * random.nextDouble() - 0.27;
        double xSpeed = 3 * random.nextGaussian();
        double angleSpeed = 2 * random.nextGaussian();
        double force = 20 * random.nextDouble() - 10;
        setState(pole, x, angle, xSpeed, angleSpeed, force);
        boolean failed = pole.updatePoleSystem();
        Csv.row(
            out, x, angle, xSpeed, angleSpeed, force, pole.getLocCar(), pole.getAngPole(), pole.getRateLocCar(),
            pole.getRateAngPole(), failed);
      }
    }
  }

  public static void setState(Pole pole, double x, double angle, double xSpeed, double angleSpeed, double force) {
    Old.set(pole, "loc_cart", x);
    Old.set(pole, "ang_pole", angle);
    Old.set(pole, "rate_loc_cart", xSpeed);
    Old.set(pole, "rate_ang_pole", angleSpeed);
    Old.set(pole, "force_cart", force);
  }

  /** Four inputs, one output: weights near a controller that works, so short and long runs both occur. */
  private static void recordEvaluations(Path file) throws IOException {
    var random = new Random(2);
    try (PrintWriter out =
        Csv.write(file, "wX,wAngle,wXSpeed,wAngleSpeed,bias,kappa,startX,startAngle,startActivation,steps,fitness")) {
      for (int i = 0; i < EVALUATIONS; i++) {
        double spread = i % 2 == 0 ? 0.2 : 3;
        double[] w = {
          0.5 + spread * random.nextGaussian(),
          4 + spread * random.nextGaussian(),
          1 + spread * random.nextGaussian(),
          1 + spread * random.nextGaussian()
        };
        double bias = 0.1 * spread * random.nextGaussian();
        double kappa = i % 4 < 2 ? 0 : 0.4 * random.nextDouble() - 0.2;
        long seed = random.nextLong();
        var start = new Random(seed);
        double startX = 2.0 * (start.nextDouble() - 0.5) * 1.8;
        double startAngle = 2.0 * (start.nextDouble() - 0.5) * (Math.PI / 15.0);
        Net net = controller(w, bias, kappa);
        long netSeed = random.nextLong();
        Old.set(net, "random", new Random(netSeed));
        net.randomInitActivity();
        double startActivation = net.getOutputNeurons().neuron(0).getActivation();
        Old.set(net, "random", new Random(netSeed));
        Pole pole = Old.pole(seed);
        pole.evaluate(net);
        Csv.row(
            out, w[0], w[1], w[2], w[3], bias, kappa, startX, startAngle, startActivation, (int) pole.getSimTime(),
            pole.getOutputPerf());
      }
    }
  }

  public static Net controller(double[] weights, double bias, double kappa) {
    var net = new Net();
    net.setTransferfunction(Transferfunction.TANH);
    for (int i = 0; i < weights.length; i++) {
      net.addNeuron(NeuronType.INPUT);
    }
    var output = net.addNeuron(NeuronType.OUTPUT);
    output.setBias(bias);
    output.setKappa(kappa);
    for (int i = 0; i < weights.length; i++) {
      net.addSynapse(net.getNeuron(i), output, weights[i], ProcessMode.DYNAMIC);
    }
    return net;
  }
}
