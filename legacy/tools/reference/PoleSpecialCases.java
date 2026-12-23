package reference;

import Evolution.Pole.Pole;
import cholsey.Net;
import cholsey.ProcessMode;
import cholsey.Transferfunction;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

/** Cases of the pole simulator that {@link PolePhysics} does not contain. */
public final class PoleSpecialCases {
  static final int EVALUATIONS = 64;
  /** Steps before the end, and how many of them count for the fitness. */
  private static final int[][] DURATIONS = {{1000, 1000}, {1000, 800}, {300, 300}, {1200, 1000}};

  private PoleSpecialCases() {}

  static void record(Path folder) throws IOException {
    recordSteps(folder.resolve("special-steps.csv"));
    recordEvaluations(folder.resolve("special-evaluations.csv"));
  }

  /** Same columns as steps.csv. All combinations of zero and non-zero values, on, inside and beyond both limits. */
  private static void recordSteps(Path file) throws IOException {
    double angleLimit = Math.PI / 12;
    double[] some = {-1, 0, 1};
    var pole = Old.pole(1);
    try (PrintWriter out =
        Csv.write(file, "x,angle,xSpeed,angleSpeed,force,xAfter,angleAfter,xSpeedAfter,angleSpeedAfter,failed")) {
      for (double x : new double[] {-2.45, -2.4, 0, 2.4, 2.45}) {
        for (double angle : new double[] {-0.27, -angleLimit, 0, angleLimit, 0.27}) {
          for (double xSpeed : some) {
            for (double angleSpeed : some) {
              for (double force : new double[] {-10, 0, 10}) {
                PolePhysics.setState(pole, x, angle, xSpeed, angleSpeed, force);
                boolean failed = pole.updatePoleSystem();
                Csv.row(
                    out, x, angle, xSpeed, angleSpeed, force, pole.getLocCar(), pole.getAngPole(),
                    pole.getRateLocCar(), pole.getRateAngPole(), failed);
              }
            }
          }
        }
      }
    }
  }

  /**
   * Like evaluations.csv, but also with the sigmoid (force = 10 * (2 * output - 1)), with only x and angle as inputs,
   * with a self-connection of the output neuron, and with steps at the start that do not count.
   */
  private static void recordEvaluations(Path file) throws IOException {
    var random = new Random(4);
    try (PrintWriter out =
        Csv.write(
            file,
            "transfer,inputs,wX,wAngle,wXSpeed,wAngleSpeed,wSelf,bias,kappa,maxSteps,scoredSteps,"
                + "startX,startAngle,startActivation,steps,fitness")) {
      for (int i = 0; i < EVALUATIONS; i++) {
        var transfer = i % 2 == 0 ? Transferfunction.TANH : Transferfunction.SIGM;
        int inputs = i / 2 % 4 == 3 ? 2 : 4;
        int[] duration = DURATIONS[i / 8 % DURATIONS.length];
        // Weights near a controller that works; the sigmoid needs twice the weights for the same force.
        double[] w = {0.5, 4, 1, 1};
        for (int k = 0; k < w.length; k++) {
          w[k] = k < inputs ? (i % 2 + 1) * (w[k] + 0.4 * random.nextGaussian()) : 0;
        }
        double self = random.nextGaussian();
        double bias = 0.05 * random.nextGaussian();
        double kappa = 0.6 * random.nextDouble() - 0.3;
        double startX = 2 * (random.nextDouble() - 0.5) * 1.8;
        double startAngle = 2 * (random.nextDouble() - 0.5) * (Math.PI / 15);
        double startActivation = 2 * random.nextDouble() - 1;
        Net net = controller(transfer, Arrays.copyOf(w, inputs), self, bias, kappa);
        Pole pole = evaluate(net, duration[0], duration[1], startX, startAngle, startActivation);
        Csv.row(
            out, transfer.toXML(), inputs, w[0], w[1], w[2], w[3], self, bias, kappa, duration[0], duration[1],
            startX, startAngle, startActivation, (int) pole.getSimTime(), pole.getOutputPerf());
      }
    }
  }

  static Net controller(Transferfunction transfer, double[] weights, double self, double bias, double kappa) {
    Net net = PolePhysics.controller(weights, bias, kappa);
    net.setTransferfunction(transfer);
    var output = net.getOutputNeurons().neuron(0);
    net.addSynapse(output, output, self, ProcessMode.DYNAMIC);
    return net;
  }

  static Pole evaluate(
      Net net, int maxSteps, int scoredSteps, double startX, double startAngle, double startActivation) {
    var pole = Old.pole(0);
    // In this order: the setters limit each other, and at first both are 1000.
    pole.setTimeTestNr(scoredSteps);
    pole.setTimeMaxNr(maxSteps);
    // The old code draws the start itself, so it is given generators that return the wanted start.
    Old.set(pole, "rand", fixed(startX / 1.8 / 2 + 0.5, startAngle / (Math.PI / 15) / 2 + 0.5));
    Old.set(net, "random", fixed((startActivation + 1) / 2));
    pole.evaluate(net);
    return pole;
  }

  private static Random fixed(double... values) {
    return new Random() {
      private int next;

      @Override
      public double nextDouble() {
        return next < values.length ? values[next++] : 0;
      }
    };
  }
}
