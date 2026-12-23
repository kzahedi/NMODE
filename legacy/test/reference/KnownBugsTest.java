package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import Evolution.EvoObject;
import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import util.io.EvoTaskXMLHandler;
import util.misc.Functions;

/**
 * Shows that the bugs listed in doc/refactoring/PLAN.md exist in the old code. These tests pass because the old code is
 * wrong. The numbers are those of the list.
 */
class KnownBugsTest {

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  @Test
  void bug1_populationCollapsesWhenAllAreEquallyGood() {
    var population = Old.population("p", 50, 1);
    population.setCostNeu(0);
    population.setCostSyn(0);
    population.reproduction();
    population.variation();
    Old.individuals(population).forEach(e -> e.setOutPerf(1, 0, 0));
    assertEquals(51, Old.individuals(population).size());
    population.selection();
    assertEquals(1, Old.individuals(population).size());
  }

  @Test
  void bug2_negativeKappaIsNotWritten() {
    var net = new Net();
    Neuron neuron = net.addNeuron(NeuronType.HIDDEN);
    neuron.setKappa(0.5);
    assertTrue(net.toXML().contains("Kappa"));
    neuron.setKappa(-0.5);
    assertFalse(net.toXML().contains("Kappa"));
  }

  @Test
  void bug3_tanhOfLargeValuesIsNotANumber() {
    assertTrue(Double.isNaN(Functions.tanh(800)));
  }

  @Test
  void bug4_derivativeOfTanhIsWrong() {
    double correct = 1 - Math.tanh(1) * Math.tanh(1);
    assertEquals(0.41997, correct, 1e-5);
    assertEquals(-0.18611, Functions.tanh1(1), 1e-5);
  }

  @Test
  void bug5_sameSeedGivesDifferentGaussValues() {
    var random = new Random(1);
    var again = new Random(1);
    var a = new Evolution.Population(null, "a", 50, random, new Evolution.Random.Gauss(0, 1),
        new Evolution.Random.Poisson(random));
    var b = new Evolution.Population(null, "b", 50, again, new Evolution.Random.Gauss(0, 1),
        new Evolution.Random.Poisson(again));
    for (var p : new Evolution.Population[] {a, b}) {
      p.popStructureInit();
      p.reproduction();
      p.variation();
    }
    assertNotEquals(xml(a), xml(b));
  }

  private static String xml(Evolution.Population population) {
    var text = new StringBuilder();
    Old.individuals(population).forEach(e -> text.append(e.getNet().toXML()));
    return text.toString();
  }

  @Test
  void bug6_forceCostIgnoresAllButTheLastStep() {
    var pole = Old.pole(3);
    pole.setCostForce(1);
    pole.evaluate(PolePhysics.controller(new double[] {0.5, 4, 1, 1}, 0, 0));
    assertEquals(1000, pole.getSimTime());
    assertEquals(pole.getTimeStep(), Old.getDouble(pole, "time_integral"));
  }

  @Test
  void bug8_isolatedNeuronsAreKept() {
    int isolated = 0;
    for (int seed = 0; seed < 200; seed++) {
      var net = new Net();
      for (int i = 0; i < 4; i++) {
        net.addNeuron(NeuronType.INPUT);
      }
      net.addNeuron(NeuronType.OUTPUT);
      var individual = new EvoObject(0, new Random(seed), Old.gauss(seed));
      individual.setNet(net);
      individual.insNeu(1, 1, 0.1, 100, 0, 0, 0, 0, 0);
      for (int i = 0; i < net.size(); i++) {
        if (net.getNeuron(i).getNeuronType() == NeuronType.HIDDEN && isIsolated(net, net.getNeuron(i))) {
          isolated++;
        }
      }
    }
    assertTrue(isolated > 0);
  }

  private static boolean isIsolated(Net net, Neuron neuron) {
    return Networks.synapses(net).stream().noneMatch(s -> s.getSource() == neuron || s.getDestination() == neuron);
  }

  @Test
  void bug12_evolutionFileReaderIgnoresKappa() throws Exception {
    Path source = TestData.folder("files").resolve("evolution.xml");
    var net = new Net();
    net.addNeuron(NeuronType.INPUT);
    Neuron output = net.addNeuron(NeuronType.OUTPUT);
    output.setKappa(0.5);
    net.addSynapse(net.getNeuron(0), output, 1, ProcessMode.DYNAMIC);
    var individual = new EvoObject(0, new Random(1), Old.gauss(1));
    individual.setNet(net);
    String all = Files.readString(source);
    Path file = Files.createTempFile("kappa", ".xml");
    try {
      Files.writeString(
          file,
          all.substring(0, all.indexOf("<Evolution>"))
              + "<Evolution><Generation Index=\"0\"><Population Name=\"p\" Index=\"0\">\n"
              + individual.toXML(0)
              + "</Population></Generation></Evolution>");
      assertTrue(Files.readString(file).contains("Kappa=\"0.5\""));
      Net read = new EvoTaskXMLHandler().readNetFromFile(file.toString(), 0, 0, 0);
      assertEquals(2, read.size());
      assertEquals(0, read.getNeuron(1).getKappa());
    } finally {
      Files.delete(file);
    }
  }
}
