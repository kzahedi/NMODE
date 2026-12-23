package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import Evolution.EvoObject;
import Evolution.Evolution;
import Evolution.Pole.Pole;
import Evolution.PopState;
import Evolution.Population;
import Evolution.Random.Gauss;
import Evolution.SRNVariation;
import cholsey.LearningRuleClassLoader;
import cholsey.Net;
import cholsey.Neuron;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import cholsey.Synapse;
import cholsey.SynapseMode;
import cholsey.SynapseType;
import cholsey.Transferfunction;
import java.io.File;
import java.io.StringBufferInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import util.io.EvoTaskXMLHandler;
import util.io.EvolutionSaxHandler;
import util.io.EvolutionSaxHandlerThread;
import util.io.XMLHandler;
import util.misc.Functions;

/**
 * Shows that the bugs listed in doc/refactoring/PLAN.md exist in the old code. These tests pass because the old code is
 * wrong. The numbers are those of the list. Bugs 6 and 7 are in {@link KnownBugsPoleTest}, bugs 10, 11 and 15 in
 * {@link KnownBugsHintonTest}.
 */
class KnownBugsTest {
  private static final List<String> PARAMETER_FILES = List.of("khepParam", "polParam", "parity2", "parity5");

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  /** Reading a parameter file selects a learning rule for the whole program, which would disturb other tests. */
  @AfterEach
  void forgetLearningRule() {
    Old.set(new LearningRuleClassLoader(), "selectedIndex", -1);
  }

  // Bug 1: the spread of the fitness.

  @Test
  void bug1_populationCollapsesWhenAllAreEquallyGood() {
    Population population = freeStructure(1);
    individuals(population).forEach(e -> e.setOutPerf(1, 0, 0));
    assertEquals(51, individuals(population).size());
    assertEquals(0, population.sqrtVarPerformance());
    population.selection();
    assertEquals(1, individuals(population).size());
    assertEquals(2, population.getCurrentPopSize());
  }

  @Test
  void bug1_populationDiesOutWithoutASavedBest() {
    Population population = freeStructure(1);
    population.setSaveNBest(0);
    individuals(population).forEach(e -> e.setOutPerf(1, 0, 0));
    population.selection();
    assertEquals(0, individuals(population).size());
  }

  /** The smallest difference is enough to keep the size, so it is the zero spread that does the damage. */
  @Test
  void bug1_needsExactlyEqualFitness() {
    Population population = freeStructure(1);
    List<EvoObject> all = individuals(population);
    all.forEach(e -> e.setOutPerf(1, 0, 0));
    all.getLast().setOutPerf(1 + 1e-9, 0, 0);
    population.selection();
    assertTrue(population.getCurrentPopSize() > 30, "size " + population.getCurrentPopSize());
  }

  /** A single network without a valid fitness has the same effect on everybody. */
  @Test
  void bug1_oneInvalidFitnessIsEnough() {
    for (double invalid : new double[] {Double.NaN, Double.POSITIVE_INFINITY}) {
      Population population = freeStructure(1);
      List<EvoObject> all = individuals(population);
      for (int i = 0; i < all.size(); i++) {
        all.get(i).setOutPerf(i, 0, 0);
      }
      all.get(20).setOutPerf(invalid, 0, 0);
      population.selection();
      assertEquals(1, individuals(population).size());
    }
  }

  /** With the built-in costs, networks of equal fitness still differ. The parameter files of ISEE set no costs. */
  @Test
  void bug1_isHiddenByTheDefaultCostsButNotByTheParameterFiles() {
    Population population = Old.population("p", 35, 1);
    vary(population);
    individuals(population).forEach(e -> e.setOutPerf(0, population.getCostNeu(), population.getCostSyn()));
    assertTrue(population.sqrtVarPerformance() > 1);
    for (String file : PARAMETER_FILES) {
      Population loaded = load(file);
      assertEquals(0, loaded.getCostNeu(), file);
      assertEquals(0, loaded.getCostSyn(), file);
    }
  }

  /** A varied population whose networks cost nothing. */
  private static Population freeStructure(long seed) {
    Population population = Old.population("p", 50, seed);
    population.setCostNeu(0);
    population.setCostSyn(0);
    vary(population);
    return population;
  }

  // Bugs 2 and 12: kappa in files and messages.

  @Test
  void bug2_negativeKappaIsNotWritten() {
    assertTrue(chain(0.5).toXML().contains("Kappa=\"0.5\""));
    assertFalse(chain(-0.5).toXML().contains("Kappa"));
  }

  /** What EvoSun sends is what Hinton scores: it reads the network with this reader. */
  @Test
  void bug2_hintonScoresAnotherNetwork() {
    for (double kappa : new double[] {0.5, -0.5}) {
      Net sent = chain(kappa);
      var individual = new EvoObject(0, new Random(1), Old.gauss(1));
      individual.setNet(sent);
      Net received =
          new XMLHandler().readNetFromInputStream(new StringBufferInputStream(individual.getGrammarNetString()));
      assertEquals(kappa > 0 ? kappa : 0, received.getNeuron(1).getKappa());
      for (Net net : List.of(sent, received)) {
        net.setInputNeuronValue(0, 0.3);
        net.process();
        net.process();
      }
      double difference = Math.abs(sent.getOutputNeuronValue(0) - received.getOutputNeuronValue(0));
      assertEquals(kappa > 0, difference < 1e-12, "difference " + difference);
    }
  }

  @Test
  void bug12_noReaderOfEvolutionFilesKnowsKappa() throws Exception {
    Path file = Files.createTempFile("kappa", ".xml");
    try {
      new EvoTaskXMLHandler().writeNetToFile(chain(0.5), file.toString(), "");
      assertTrue(Files.readString(file).contains("Kappa=\"0.5\""));
      // Newbury, Beaumys, Brightwell, the converter, the network editor and the pole demo.
      assertKappaIsLost(new EvoTaskXMLHandler().readNetFromFile(file.toString(), 0, 0, 0));
      // The start network of EvoSun.
      assertKappaIsLost(new EvolutionSaxHandler().readNet(file.toString(), 0, 0, 0));
      // Hinton and Reading.
      var reader = new EvolutionSaxHandlerThread(file.toString(), 0, 0, 0, () -> {}, null);
      reader.run();
      assertKappaIsLost(reader.getNet());
    } finally {
      Files.delete(file);
    }
  }

  private static void assertKappaIsLost(Net net) {
    assertEquals(2, net.size());
    assertEquals(0.25, net.getNeuron(1).getBias());
    assertEquals(0, net.getNeuron(1).getKappa());
  }

  @Test
  void bugs2And12_needMutationOfKappaWhichIsOffByDefault() {
    var kappas = kappasAfterEvolution(Old.population("p", 35, 1));
    assertTrue(kappas.stream().allMatch(k -> k == 0));
    for (String file : PARAMETER_FILES) {
      Population loaded = load(file);
      assertEquals(0, loaded.getChangeDecayProb(), file);
      assertEquals(0, loaded.getDecayLim(), file);
    }

    Population population = Old.population("p", 35, 1);
    population.setChangeDecayProb(0.3);
    population.setChangeDecayIntens(0.2);
    population.setDecayLim(0.9);
    var changed = kappasAfterEvolution(population).stream().filter(k -> k != 0).toList();
    double negative = changed.stream().filter(k -> k < 0).count() / (double) changed.size();
    assertTrue(changed.size() > 100);
    assertEquals(0.5, negative, 0.25);
  }

  private static List<Double> kappasAfterEvolution(Population population) {
    var random = new Random(2);
    var kappas = new ArrayList<Double>();
    for (int generation = 0; generation < 20; generation++) {
      vary(population);
      for (EvoObject e : individuals(population)) {
        for (int i = 0; i < e.getNet().size(); i++) {
          kappas.add(e.getNet().getNeuron(i).getKappa());
        }
        e.setOutPerf(100 * random.nextDouble(), population.getCostNeu(), population.getCostSyn());
      }
      population.selection();
    }
    return kappas;
  }

  /** One input, one output with a bias and this kappa. */
  private static Net chain(double kappa) {
    var net = new Net();
    net.addNeuron(NeuronType.INPUT);
    Neuron output = net.addNeuron(NeuronType.OUTPUT);
    output.setBias(0.25);
    output.setKappa(kappa);
    net.addSynapse(net.getNeuron(0), output, 1, ProcessMode.DYNAMIC);
    return net;
  }

  // Bugs 3 and 4: tanh.

  @Test
  void bug3_tanhOfLargeValuesIsNotANumber() {
    assertEquals(1, Functions.tanh(700));
    assertTrue(Double.isNaN(Functions.tanh(800)));
    assertTrue(Double.isNaN(Functions.tanh(-800)));
  }

  @Test
  void bug4_derivativeOfTanhIsWrong() {
    double correct = 1 - Math.tanh(1) * Math.tanh(1);
    assertEquals(0.41997, correct, 1e-5);
    assertEquals(-0.18611, Functions.tanh1(1), 1e-5);
    assertEquals(1 - Math.tan(1) * Math.tanh(1), Functions.tanh1(1), 1e-12);
  }

  // Bug 5: random generators.

  /**
   * Two generators in one program always differ, so that would prove nothing. Two programs that do exactly the same
   * must differ too, and they do, in every generator.
   */
  @Test
  void bug5_everyGeneratorStartsDifferentlyInEveryProgram() throws Exception {
    List<String> first = startValues();
    List<String> second = startValues();
    assertEquals(6, first.size());
    assertEquals(6, second.size());
    for (int i = 0; i < first.size(); i++) {
      String name = first.get(i).split(" ")[0];
      assertEquals(name, second.get(i).split(" ")[0]);
      assertNotEquals(first.get(i), second.get(i));
    }
  }

  private static List<String> startValues() throws Exception {
    Process process =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Djava.awt.headless=true",
                "-XX:+UseSerialGC",
                "-cp",
                System.getProperty("java.class.path"),
                StartValues.class.getName())
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(0, process.waitFor(), output);
    return output.lines().filter(line -> line.startsWith("Evolution.") || line.startsWith("cholsey.")).toList();
  }

  /** Prints the first number of each generator, as a program sees it that has just been started. */
  static final class StartValues {
    public static void main(String[] arguments) throws Exception {
      var evolution = new Evolution(1, 35);
      print(Evolution.class, evolution, "intRand");
      print(Evolution.class, evolution, "uniRand");
      print(Gauss.class, new Gauss(0, 1), "rand");
      print(Net.class, new Net(), "random");
      print(SRNVariation.class, null, "random");
      print(Pole.class, new Pole(), "rand");
    }

    private static void print(Class<?> type, Object owner, String name) throws Exception {
      var field = type.getDeclaredField(name);
      field.setAccessible(true);
      System.out.println(type.getName() + "." + name + " " + ((Random) field.get(owner)).nextLong());
    }
  }

  /** The other half: with those generators replaced, the evolution repeats exactly. */
  @Test
  void bug5_isTheOnlyReasonWhyRunsDiffer() {
    var texts = new ArrayList<String>();
    for (int i = 0; i < 2; i++) {
      Population population = Old.population("p", 35, 1);
      Pole pole = Old.pole(2);
      var random = new Random(3);
      for (int generation = 0; generation < 5; generation++) {
        vary(population);
        Old.evaluate(population, pole, random);
        population.selection();
      }
      var text = new StringBuilder();
      individuals(population).forEach(e -> text.append(e.getPerformance()).append(e.getNet().toXML()));
      texts.add(text.toString());
    }
    assertEquals(texts.get(0), texts.get(1));
  }

  // Bugs 8 and 13: isolated neurons.

  /**
   * A new neuron without a connection is deleted, unless an earlier one in the same call got a connection. So the first
   * neuron that stays always has one, and isolated ones only come after it.
   */
  @Test
  void bug8_isolatedNeuronsAreKeptAfterAConnectedOne() {
    int isolated = 0;
    for (long seed : seeds(500)) {
      List<Boolean> added = isolatedNewNeurons(seed, 100);
      if (!added.isEmpty()) {
        assertFalse(added.getFirst());
      }
      isolated += (int) added.stream().filter(i -> i).count();
    }
    assertTrue(isolated > 100, "isolated " + isolated);
  }

  /** The call ends with the first neuron that stays, so the flag is never old. The other settings are the same. */
  @Test
  void bug8_doesNotHappenWhenOnlyOneNeuronIsAdded() {
    for (long seed : seeds(500)) {
      assertFalse(isolatedNewNeurons(seed, 1).contains(true));
    }
  }

  private static List<Boolean> isolatedNewNeurons(long seed, int maximum) {
    var individual = new EvoObject(0, new Random(seed), Old.gauss(seed));
    individual.setNet(unconnected());
    individual.insNeu(1, 1, 0.1, maximum, 0, 0, 0, 0, 0);
    return hidden(individual.getNet()).stream().map(n -> isIsolated(individual.getNet(), n)).toList();
  }

  /**
   * The deletion of synapses comes next and removes isolated neurons without using random numbers. One difference is
   * left: within the same call, an isolated neuron counts towards the maximum number of hidden neurons.
   */
  @Test
  void bug8_hasNoEffectWhenSynapsesAreDeletedAfterwards() {
    int isolated = 0;
    for (long seed : seeds(500)) {
      var individuals = new ArrayList<EvoObject>();
      for (int i = 0; i < 2; i++) {
        var individual = new EvoObject(0, new Random(seed), Old.gauss(seed));
        individual.setNet(unconnected());
        individual.insNeu(1, 1, 0.1, 100, 0, 0, 0, 0, 0);
        individuals.add(individual);
      }
      // What the correct code would have done.
      Net corrected = individuals.get(1).getNet();
      for (Neuron neuron : hidden(corrected)) {
        if (isIsolated(corrected, neuron)) {
          corrected.delNeuron(neuron);
          isolated++;
        }
      }
      individuals.forEach(e -> e.delSyn(0.1));
      assertEquals(corrected.toXML(), individuals.get(0).getNet().toXML());
    }
    assertTrue(isolated > 100);
    assertTrue(Old.population("p", 35, 1).getDelSynProb() > 0);
    for (String file : PARAMETER_FILES) {
      Population loaded = load(file);
      assertTrue(loaded.getDelSynProb() > 0 || loaded.getInsNeuProb() == 0, file);
    }
  }

  /** The deletion of neurons comes last, and nothing looks for neurons that have lost their only partner. */
  @Test
  void bug13_deletingNeuronsLeavesIsolatedOnes() {
    Population population = Old.population("p", 35, 1);
    var random = new Random(2);
    int isolated = 0;
    int all = 0;
    for (int generation = 0; generation < 50; generation++) {
      vary(population);
      for (EvoObject e : individuals(population)) {
        for (Neuron neuron : hidden(e.getNet())) {
          all++;
          isolated += isIsolated(e.getNet(), neuron) ? 1 : 0;
        }
        e.setOutPerf(100 * random.nextDouble(), population.getCostNeu(), population.getCostSyn());
      }
      population.selection();
    }
    assertTrue(isolated > 20, isolated + " of " + all);

    population = Old.population("p", 35, 1);
    population.setDelNeuProb(0);
    for (int generation = 0; generation < 10; generation++) {
      vary(population);
      for (EvoObject e : individuals(population)) {
        assertTrue(hidden(e.getNet()).stream().noneMatch(n -> isIsolated(e.getNet(), n)));
        e.setOutPerf(random.nextDouble(), 0.01, 0.01);
      }
      population.selection();
    }
  }

  private static Net unconnected() {
    var net = new Net();
    for (int i = 0; i < 4; i++) {
      net.addNeuron(NeuronType.INPUT);
    }
    net.addNeuron(NeuronType.OUTPUT);
    return net;
  }

  private static List<Neuron> hidden(Net net) {
    var neurons = new ArrayList<Neuron>();
    for (int i = 0; i < net.getHiddenNeurons().size(); i++) {
      neurons.add(net.getHiddenNeurons().neuron(i));
    }
    return neurons;
  }

  /** Like the old code, a connection to itself does not count. */
  private static boolean isIsolated(Net net, Neuron neuron) {
    return Networks.synapses(net).stream()
        .noneMatch(s -> (s.getSource() == neuron) != (s.getDestination() == neuron));
  }

  // Bugs 9 and 16: networks with dynamic synapses.

  @Test
  void bug9_dalesRuleDoesNothing() {
    String without = dynamicNetworks(EvoObject.SYN_INS_MODE_DEFAULT);
    assertEquals(without, dynamicNetworks(EvoObject.SYN_INS_MODE_DALE));
    assertEquals(without, dynamicNetworks(EvoObject.SYN_INS_MODE_DALE_2));
    assertFalse(without.contains("DaleMode=\"excitatory\"") || without.contains("DaleMode=\"inhibitory\""));
    assertTrue(without.contains("mixed"), "a neuron that excites and inhibits breaks Dale's rule");
  }

  private static String dynamicNetworks(int mode) {
    Old.set(new SRNVariation(), "random", new Random(4));
    Population population = Old.population("p", 35, 1);
    Old.set(population, "synapseMode", SynapseMode.DYNAMIC);
    population.setSynapseInsertionMode(mode);
    population.popStructureInit();
    var random = new Random(2);
    var text = new StringBuilder();
    for (int generation = 0; generation < 5; generation++) {
      vary(population);
      for (EvoObject e : individuals(population)) {
        Net net = e.getNet();
        text.append(net.toXML());
        List<Synapse> synapses = Networks.synapses(net);
        for (Synapse a : synapses) {
          for (Synapse b : synapses) {
            if (a.getSource() == b.getSource() && a.type() != b.type()) {
              text.append("mixed");
            }
          }
        }
        e.setOutPerf(random.nextDouble(), 0, 0);
      }
      population.selection();
    }
    return text.toString();
  }

  /** The same dead code should give new synapses a random type in the default mode. */
  @Test
  void bug9_newDynamicSynapsesAreAllInhibitory() {
    var individual = new EvoObject(0, new Random(1), Old.gauss(1));
    Net net = unconnected();
    for (int i = 0; i < 4; i++) {
      net.addNeuron(NeuronType.OUTPUT);
    }
    net.setSynapseMode(SynapseMode.DYNAMIC);
    individual.setNet(net);
    var synapses = individual.insSyn(1, 1, EvoObject.SYN_INS_MODE_DEFAULT);
    SRNVariation.insertSynapse(net, synapses, EvoObject.SYN_INS_MODE_DEFAULT);
    assertEquals(45, synapses.size());
    for (int i = 0; i < synapses.size(); i++) {
      assertEquals(SynapseType.INHIBITORY, synapses.synapse(i).type());
    }
  }

  /** The learning parameters are one value for the whole program, so a parent cannot pass them on. */
  @Test
  void bug16_learningParametersAreNotInherited() {
    double before = SRNVariation.getAlpha();
    try {
      Population population = Old.population("p", 35, 1);
      Old.set(population, "synapseMode", SynapseMode.DYNAMIC);
      population.popStructureInit();
      // Mutation is allowed, but so rare that it does not happen here.
      Old.set(population, "alphaProbability", 1e-12);
      Old.set(population, "alphaMax", 1.0);
      individuals(population).getFirst().getNet().setAlpha(0.9);
      SRNVariation.setInitialValue(0.2, 0, 0, 0);
      vary(population);
      var offspring = population.getOffspring();
      assertEquals(35, offspring.size());
      for (int i = 0; i < offspring.size(); i++) {
        assertEquals(0.2, offspring.object(i).getNet().getNeuron(0).getAlpha());
      }
    } finally {
      SRNVariation.setInitialValue(before, 0, 0, 0);
    }
  }

  // Bug 14: the bias at its limit.

  /** Weight and kappa turn back at the limit, and so does a positive bias. A negative one jumps to the other end. */
  @Test
  void bug14_negativeBiasJumpsToThePositiveLimit() {
    int jumps = 0;
    for (long seed : seeds(200)) {
      double negative = biasAfterMutation(-9.9, seed);
      double positive = biasAfterMutation(9.9, seed);
      assertTrue(positive > 8 && positive < 10, "positive " + positive);
      assertTrue(negative < -8 || negative == 10, "negative " + negative);
      jumps += negative == 10 ? 1 : 0;
    }
    // 37 % of the changes go beyond the limit.
    assertEquals(74, jumps, 15);
  }

  private static double biasAfterMutation(double bias, long seed) {
    var net = new Net();
    net.addNeuron(NeuronType.OUTPUT).setBias(bias);
    var individual = new EvoObject(0, new Random(seed), Old.gauss(seed));
    individual.setNet(net);
    individual.biasVar(1, 0.3, 10);
    return net.getNeuron(0).getBias();
  }

  // Bug 17: the statistics.

  /** They are collected after the selection, when those without offspring are gone. */
  @Test
  void bug17_monitorShowsTheMeanOfTheSurvivors() {
    Population population = Old.population("p", 35, 1);
    vary(population);
    List<EvoObject> all = individuals(population);
    for (int i = 0; i < all.size(); i++) {
      all.get(i).setOutPerf(i, 0, 0);
    }
    assertEquals(17.5, population.avgPerformance());
    population.selection();
    var state = new PopState();
    state.fillPopState(population);
    assertTrue(state.getAvgSysPerf() > 18.5, "mean " + state.getAvgSysPerf());
  }

  private static void vary(Population population) {
    population.reproduction();
    population.variation();
  }

  /** The generators of neighbouring seeds begin with similar numbers, so the seeds are random themselves. */
  private static long[] seeds(int count) {
    return new Random(1).longs(count).toArray();
  }

  private static List<EvoObject> individuals(Population population) {
    return Old.individuals(population);
  }

  /** The parameter files that come with ISEE; the build copies them into the working directory. */
  private static Population load(String name) {
    Population population = Old.population("p", 35, 1);
    population.fillPopParamXml(new File("xml/config/EvoSun/" + name + ".xml"));
    assertEquals(Transferfunction.TANH, population.getTransferfunction());
    return population;
  }
}
