package reference;

import brightwell.analyser.DataStorage;
import brightwell.analyser.Tool;
import brightwell.control.Butler;
import brightwell.gui.drawingplane.DrawingPlane;
import cholsey.Net;
import isee.brightwell.Setup;
import isee.cholsey.Genome;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import org.apache.log4j.Level;
import org.apache.log4j.Logger;

/** Runs an original tool of Brightwell as the program did: the same settings, the same method, no window. */
final class OldTool {
  private final Tool tool;
  private final DataStorage settings = new DataStorage();
  private final Butler butler = new Butler();

  /** Without this, the log of the old tools fills the memory. */
  static PrintStream silence() {
    PrintStream out = Old.silence();
    for (String name : List.of("brightwell", "util.misc")) {
      Logger.getLogger(name).setLevel(Level.OFF);
    }
    return out;
  }

  OldTool(Tool tool, Net net) {
    this.tool = tool;
    tool.init();
    tool.setParent(butler);
    settings.setNet(net);
    settings.setInialActivityMode(DataStorage.INITIAL_ACTIVITY_USER_DEFINED);
  }

  /** What the user enters in the panel of the tool. For a list, the number of the choice as text. */
  OldTool enter(String name, Object value) {
    Old.set(((Map<?, ?>) get(tool, "hashtable")).get(name), "value", value);
    return this;
  }

  OldTool iterations(int warmUp, int draw) {
    settings.setConvergenceIterations(warmUp);
    settings.setDrawIterations(draw);
    return this;
  }

  OldTool x(double from, double to, int pixels) {
    settings.setXRange(from, to);
    settings.setWindowSize(pixels, settings.getWindowSize()[1]);
    return this;
  }

  OldTool y(double from, double to, int pixels) {
    settings.setYRange(from, to);
    settings.setWindowSize(settings.getWindowSize()[0], pixels);
    return this;
  }

  OldTool randomStart() {
    settings.setInialActivityMode(DataStorage.INITIAL_ACTIVITY_RANDOM);
    return this;
  }

  OldTool stopAfter(int points) {
    butler.stopAfter = points;
    return this;
  }

  /** The windows it opened, with everything that was drawn. */
  List<DrawingPlane> run() {
    return run(null);
  }

  /** @param random replaces the random numbers of the network, if not null */
  List<DrawingPlane> run(java.util.Random random) {
    butler.windows.clear();
    Old.set(tool, "doAnalysis", true);
    tool.setDataStorage(settings);
    if (random != null) {
      Old.set(get(tool, "net"), "random", random);
    }
    tool.doAnalysis();
    return List.copyOf(butler.windows);
  }

  static Object get(Object target, String name) {
    for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
      try {
        Field field = c.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
      } catch (NoSuchFieldException e) {
        // Perhaps in the superclass.
      } catch (IllegalAccessException e) {
        throw new IllegalStateException(e);
      }
    }
    throw new IllegalArgumentException(target.getClass() + " has no field " + name);
  }

  /** The old network for a genome with conventional synapses. */
  static Net net(Genome genome) {
    var net = new Net();
    net.setTransferfunction(
        genome.transfer() == isee.cholsey.Transfer.TANH
            ? cholsey.Transferfunction.TANH
            : cholsey.Transferfunction.SIGM);
    for (var n : genome.neurons()) {
      net.addNeuron(n.bias(), 0, 0, cholsey.ProcessMode.DYNAMIC, type(n.type())).setKappa(n.kappa());
    }
    for (var s : genome.synapses()) {
      net.addSynapse(net.getNeuron(s.source()), net.getNeuron(s.target()), s.strength());
    }
    return net;
  }

  static Net net(Setup setup) {
    Net net = net(setup.genome());
    for (int i = 0; i < net.size(); i++) {
      net.getNeuron(i).setActivation(setup.start().get(i));
    }
    return net;
  }

  private static cholsey.NeuronType type(isee.cholsey.NeuronType type) {
    return switch (type) {
      case INPUT -> cholsey.NeuronType.INPUT;
      case OUTPUT -> cholsey.NeuronType.OUTPUT;
      case HIDDEN -> cholsey.NeuronType.HIDDEN;
      case READ_BUFFER -> cholsey.NeuronType.READ_BUFFER;
    };
  }
}
