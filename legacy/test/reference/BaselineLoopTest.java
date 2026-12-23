package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import Evolution.EvoObject;
import Evolution.Evolution;
import Evolution.Pole.Pole;
import Evolution.Population;
import Evolution.Random.Poisson;
import cholsey.Net;
import java.awt.event.ActionListener;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The baseline driver takes a shortcut: it calls the pole simulator directly. Here the old program takes its own way,
 * Evolution.evoStep with every network sent as XML over TCP to Pole.evaluateControllers, and must end up with exactly
 * the same population.
 */
class BaselineLoopTest {
  private static final int GENERATIONS = 40;
  private static final int SIZE = 50;

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  @Test
  @Timeout(120)
  void driverEqualsOldProgram() throws Exception {
    for (int seed : new int[] {1, 2, 3}) {
      Population direct = Old.population("p", SIZE, seed);
      Pole pole = Old.pole(seed + 2);
      Baseline.run(0, GENERATIONS, direct, pole, new Random(seed + 3),
          new PrintWriter(OutputStream.nullOutputStream()));
      Population original = originalProgram(seed, pole.getTimeMaxNr());
      assertTrue(direct.bestOutPerf() > 20, "nothing was learned, so the comparison says little");
      assertEquals(text(direct), text(original), "seed " + seed);
    }
  }

  private static Population originalProgram(int seed, int steps) throws Exception {
    var evolution = new Evolution(1, SIZE);
    Population population = evolution.getPopulations().getPop(0);
    var random = new Random(seed);
    Old.set(population, "uniRand", random);
    Old.set(population, "poissonRand", new Poisson(random));
    Old.set(population, "gaussRand", Old.gauss(seed + 1));
    // The window sends its own number of steps; the baseline uses that of the pole simulator.
    population.setWarmUpSpan(0);
    population.setEvalTestSteps(steps);
    ActionListener nobody = e -> {};
    evolution.setEvoCtrlPanel(nobody);
    evolution.setTaskCtrlPanel(nobody);
    evolution.setNetRankPanel(nobody);
    evolution.setMonitorPanel(nobody);
    population.setPopParameterLoadSavePanel(nobody);
    Old.set(evolution, "out", new PrintWriter(OutputStream.nullOutputStream()));

    var networkSeeds = new Random(seed + 3);
    var pole = new Pole() {
      @Override
      public void evaluate(Net net) {
        Old.set(net, "random", new Random(networkSeeds.nextLong()));
        super.evaluate(net);
      }
    };
    Old.prepare(pole, seed + 2);
    try (var server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        var client = new Socket(server.getInetAddress(), server.getLocalPort());
        var accepted = server.accept()) {
      client.setTcpNoDelay(true);
      accepted.setTcpNoDelay(true);
      pole.setBufferedReader(new BufferedReader(new InputStreamReader(client.getInputStream())));
      pole.setPrintWriter(new PrintWriter(client.getOutputStream(), true));
      var toPole = new PrintWriter(accepted.getOutputStream(), true);
      Old.set(population, "simInput", toPole);
      Old.set(population, "simOutput", new BufferedReader(new InputStreamReader(accepted.getInputStream())));
      Thread simulator = Thread.ofPlatform().daemon().start(pole::evaluateControllers);
      population.popStructureInit();
      for (int i = 0; i < GENERATIONS; i++) {
        evolution.evoStep();
      }
      toPole.println("CLOSE");
      simulator.join();
    }
    return population;
  }

  private static String text(Population population) {
    var text = new StringBuilder();
    for (EvoObject e : Old.individuals(population)) {
      text.append(e.getPIN()).append(' ').append(e.getAge()).append(' ').append(e.getCount()).append(' ')
          .append(e.getOutPerf()).append(' ').append(e.getPerformance()).append('\n').append(e.getNet().toXML());
    }
    return text.toString();
  }
}
