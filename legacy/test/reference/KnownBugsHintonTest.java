package reference;

import static org.junit.jupiter.api.Assertions.assertEquals;

import Evolution.EvoObject;
import Evolution.Pole.Pole;
import cholsey.Net;
import cholsey.NeuronType;
import cholsey.ProcessMode;
import hinton.ambassador.AmbassadorInterface;
import hinton.ambassador.RobotStatus;
import hinton.ambassador.RobotStruct;
import hinton.analyser.Analyser;
import hinton.broker.EvoSunCom;
import hinton.executive.FitnessFunction;
import hinton.executive.ProcessParameter;
import hinton.executive.Processor;
import java.io.BufferedReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.reflect.ReflectionFactory;

/**
 * Bugs 10, 11 and 15 of doc/refactoring/PLAN.md. The processor of Hinton runs here with a robot that only counts, and
 * with an analysis window that was never opened.
 */
class KnownBugsHintonTest {
  private final Processor processor = new Processor();
  private final CountingFitness fitness = new CountingFitness();
  private int robotSteps;

  @BeforeAll
  static void silence() {
    Old.silence();
  }

  @BeforeEach
  void connect() throws Exception {
    var robot = new RobotStruct();
    robot.addOutputKey("sensor");
    robot.addInputKey("motor");
    var ambassador =
        (AmbassadorInterface)
            Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {AmbassadorInterface.class},
                (proxy, method, arguments) ->
                    switch (method.getName()) {
                      case "robotStruct" -> robot;
                      case "getRobotStatus" -> RobotStatus.OK;
                      case "update" -> {
                        robotSteps++;
                        yield null;
                      }
                      default -> null;
                    });
    processor.setAmbassador(ambassador);
    processor.setFitnessFunction(fitness);
    processor.setAnalyser(closedAnalyser());
  }

  /** The processor only asks if the analyser is visible. Its constructor needs a screen, so it is skipped. */
  private static Analyser closedAnalyser() throws Exception {
    return (Analyser)
        ReflectionFactory.getReflectionFactory()
            .newConstructorForSerialization(Analyser.class, Object.class.getDeclaredConstructor())
            .newInstance();
  }

  private static Net net() {
    var net = new Net();
    net.addNeuron(NeuronType.INPUT);
    net.addNeuron(NeuronType.OUTPUT);
    net.addSynapse(net.getNeuron(0), net.getNeuron(1), 1, ProcessMode.DYNAMIC);
    return net;
  }

  private void run(int warmUp, int cycles, int tries) {
    var parameter = new ProcessParameter();
    parameter.setNet(net());
    parameter.setWarmUpSteps(warmUp);
    parameter.setCycles(cycles);
    parameter.setTries(tries);
    processor.setParameter(parameter);
    processor.run();
  }

  /** The first of the two calls is commented out in the old code: this bug does not exist. */
  @Test
  void bug10_isRefuted_fitnessIsCalculatedOncePerStep() {
    run(0, 50, 1);
    assertEquals(50, robotSteps);
    assertEquals(50, fitness.calls);
    assertEquals(50, fitness.getFitnessValue());
  }

  /** The value is wrong, but it stays inside the processor: the fitness that is reported is right. */
  @Test
  void bug11_bestFitnessIsReadAfterTheReset() {
    var best = new ArrayList<Double>();
    for (int i = 1; i <= 4; i++) {
      fitness.reset();
      run(0, 10 * i, 1);
      best.add(Old.getDouble(processor, "bestFitnessValue"));
      assertEquals(10 * i, fitness.getFitnessValue());
    }
    // Correct would be 10, 20, 30, 40.
    assertEquals(List.of(0.0, -1.0, 0.0, -1.0), best);
  }

  /** EvoSun sends the same two numbers to both programs, and they understand them differently. */
  @Test
  void bug15_warmUpShortensTheTestInHintonButNotInThePoleDemo() {
    int warmUp = 11;
    int test = 111;
    var individual = new EvoObject(0, new Random(1), Old.gauss(1));
    individual.setNet(PolePhysics.controller(new double[] {0.5, 4, 1, 1}, 0, 0));
    String generation = "NEXT_GEN\n" + warmUp + "\n" + test + "\n0\n0\n0\n0\n1\n";
    String message = generation + "NEXT_INDY\n" + individual.getGrammarNetString() + "\n";

    var evoSun = new EvoSunCom();
    Old.set(evoSun, "in", new BufferedReader(new StringReader(message)));
    Old.set(evoSun, "running", true);
    evoSun.communicate();
    processor.setParameter(evoSun.getProcessParameter());
    processor.run();
    assertEquals(test, robotSteps);
    assertEquals(test - warmUp, fitness.calls);

    var steps = new ArrayList<Double>();
    Pole pole = Old.pole(3);
    pole.setPhasePanel(
        e -> {
          if (e.getActionCommand().equals("NEW_POINTS")) {
            steps.add(pole.getSimTime());
          }
        });
    // The first message only shortens the test, because the pole demo never takes a total below its current test
    // length of 1000. The second one is understood.
    String messages = generation + message + "SYS_PERF\n0\nCLOSE\n";
    pole.setBufferedReader(new BufferedReader(new StringReader(messages)));
    pole.setPrintWriter(new PrintWriter(OutputStream.nullOutputStream()));
    pole.evaluateControllers();
    assertEquals(warmUp + test, steps.size());
    assertEquals(test, pole.getTimeTestNr());
  }

  /** One point for every step. */
  private static final class CountingFitness extends FitnessFunction {
    private int calls;

    @Override
    public String getName() {
      return "counting";
    }

    @Override
    protected void doReset() {}

    @Override
    protected void setInitValues(RobotStruct robot) {}

    @Override
    protected void calculateStep(RobotStruct robot) {
      calls++;
      fitnessValue++;
    }
  }
}
