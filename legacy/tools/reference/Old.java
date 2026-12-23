package reference;

import Evolution.EvoObject;
import Evolution.EvoObjectList;
import Evolution.Pole.Pole;
import Evolution.Population;
import Evolution.Random.Gauss;
import Evolution.Random.Poisson;
import cholsey.Net;
import java.awt.event.ActionListener;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Access to the old code: makes it repeatable and runs it without windows.
 *
 * <p>The old code starts its random generators from the clock and keeps them private, so they are replaced by
 * reflection.
 */
public final class Old {

  private Old() {}

  /** The old code prints a lot; this silences it and returns the real output. */
  public static PrintStream silence() {
    PrintStream out = System.out;
    System.setOut(new PrintStream(OutputStream.nullOutputStream()));
    return out;
  }

  public static void set(Object target, String name, Object value) {
    try {
      field(target, name).set(target, value);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  public static double getDouble(Object target, String name) {
    try {
      return field(target, name).getDouble(target);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Field field(Object target, String name) {
    for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
      try {
        Field field = c.getDeclaredField(name);
        field.setAccessible(true);
        return field;
      } catch (NoSuchFieldException e) {
        // Perhaps in the superclass.
      }
    }
    throw new IllegalArgumentException(target.getClass() + " has no field " + name);
  }

  public static Gauss gauss(long seed) {
    var gauss = new Gauss(0, 1);
    set(gauss, "rand", new Random(seed));
    return gauss;
  }

  public static Pole pole(long seed) {
    var pole = new Pole();
    prepare(pole, seed);
    return pole;
  }

  static void prepare(Pole pole, long seed) {
    pole.setMode(Pole.EVO);
    pole.setPlotMode(Pole.SHOW_ALL);
    ActionListener nobody = e -> {};
    pole.setPhasePanel(nobody);
    pole.setFirstReturnPanel(nobody);
    pole.setClientPanel(nobody);
    pole.setParameterPanel(nobody);
    set(pole, "rand", new Random(seed));
  }

  public static Population population(String name, int size, long seed) {
    var random = new Random(seed);
    var population = new Population(null, name, size, random, gauss(seed + 1), new Poisson(random));
    population.popStructureInit();
    return population;
  }

  /** Evaluates like the old program: every network gets one try from a random start. */
  public static void evaluate(Population population, Pole pole, Random random) {
    for (EvoObject individual : individuals(population)) {
      Net net = individual.getNet().copy();
      set(net, "random", new Random(random.nextLong()));
      pole.evaluate(net);
      individual.setOutPerf(pole.getOutputPerf(), population.getCostNeu(), population.getCostSyn());
    }
  }

  /** All parents, then all offspring, in the order in which the old program evaluates them. */
  public static List<EvoObject> individuals(Population population) {
    var all = new ArrayList<EvoObject>();
    for (EvoObjectList list : List.of(population.getParents(), population.getOffspring())) {
      for (int i = 0; i < list.size(); i++) {
        all.add(list.object(i));
      }
    }
    return all;
  }
}
