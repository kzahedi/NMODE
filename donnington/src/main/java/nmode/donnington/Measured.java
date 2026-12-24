package nmode.donnington;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Any simulator, with {@link Measure}s of what the robot does. They tell one behaviour from another, and can also give
 * points: at the end of a trial, each one times its weight is added to the points of the task. Then the sum, if it is
 * positive, is multiplied for each factor, so that it counts fully only if the measure is at the upper end of its range.
 */
final class Measured implements Environment {
  static final String GROUP = "Behaviour";
  static final List<Parameter> PARAMETERS =
      List.of(
          Parameter.measures(
              "measures", "What describes the behaviour. The first two are the axes of the picture and make the classes for \"ways\"")
              .in(GROUP),
          Parameter.text("score", "Points at the end of a trial: \"measure: weight, measure: weight\"", "").in(GROUP),
          Parameter.text(
              "factors", "\"measure: share\": this share of the whole score is lost if the measure is at the lower end of its range", "")
              .in(GROUP));

  private final Environment inner;
  private final boolean both;
  private final List<Measure> measures;
  private final List<int[]> places = new ArrayList<>();
  private final List<List<Channel>> channels = new ArrayList<>();
  private final double[] weights;
  private final double[] factors;
  private List<Calculation.Collector> collectors = List.of();
  private int steps;
  private double total;

  /** The simulator as it is if nothing is measured. Closes it if something is wrong. */
  static Environment around(Environment inner, Values values) {
    return around(inner, values, false);
  }

  /** @param both whether the simulator describes the behaviour, too. Its own traits then come before those measured here. */
  static Environment around(Environment inner, Values values, boolean both) {
    try {
      List<Measure> measures = Measure.parse(values.text("measures"));
      double[] weights = numbers("score", values.text("score"), measures);
      double[] factors = numbers("factors", values.text("factors"), measures);
      for (double f : factors) {
        if (f < 0 || f > 1) {
          throw new IllegalArgumentException("factors must be from 0 to 1");
        }
      }
      return measures.isEmpty() ? inner : new Measured(inner, measures, weights, factors, both);
    } catch (IllegalArgumentException e) {
      inner.close();
      throw e;
    }
  }

  private Measured(Environment inner, List<Measure> measures, double[] weights, double[] factors, boolean both) {
    this.inner = inner;
    this.both = both;
    this.measures = measures;
    this.weights = weights;
    this.factors = factors;
    List<Channel> all = inner.everything();
    for (Measure m : measures) {
      int[] found = m.find(all);
      places.add(found);
      channels.add(Arrays.stream(found).mapToObj(all::get).toList());
      // Shows at once what is not possible.
      m.calculation().collector().start(new double[found.length], channels.getLast(), inner.stepsPerSecond());
    }
  }

  private static double[] numbers(String setting, String text, List<Measure> measures) {
    double[] numbers = new double[measures.size()];
    for (String part : text.isBlank() ? new String[0] : text.split(",")) {
      int colon = part.lastIndexOf(':');
      String name = part.substring(0, Math.max(0, colon)).strip();
      int place = measures.stream().map(Measure::name).toList().indexOf(name);
      if (place < 0) {
        throw new IllegalArgumentException(
            "%s: there is no measure \"%s\". Write \"measure: number\"".formatted(setting, colon < 0 ? part.strip() : name));
      }
      try {
        numbers[place] = Double.parseDouble(part.substring(colon + 1));
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("%s: \"%s\" has no number".formatted(setting, part.strip()), e);
      }
    }
    return numbers;
  }

  @Override
  public Environment inner() {
    return inner.inner();
  }

  @Override
  public Spec spec() {
    return inner.spec();
  }

  @Override
  public List<Channel> everything() {
    return inner.everything();
  }

  @Override
  public double[] everyValue(double[] sensors) {
    return inner.everyValue(sensors);
  }

  @Override
  public double stepsPerSecond() {
    return inner.stepsPerSecond();
  }

  @Override
  public double[] reset(long seed) {
    double[] sensors = inner.reset(seed);
    double[] all = inner.everyValue(sensors);
    collectors = new ArrayList<>();
    for (int i = 0; i < measures.size(); i++) {
      Calculation.Collector c = measures.get(i).calculation().collector();
      c.start(some(all, places.get(i)), channels.get(i), inner.stepsPerSecond());
      collectors.add(c);
    }
    steps = 0;
    total = 0;
    return sensors;
  }

  @Override
  public Step step(double[] motors) {
    Step step = inner.step(motors);
    double[] all = inner.everyValue(step.sensors());
    boolean whole = true;
    for (double value : all) {
      whole &= Double.isFinite(value);
    }
    if (whole) {
      steps++;
      for (int i = 0; i < collectors.size(); i++) {
        collectors.get(i).add(some(all, places.get(i)));
      }
    }
    total += step.reward();
    if (!step.finished()) {
      return step;
    }
    return new Step(step.sensors(), step.reward() + end() - total, true);
  }

  private double end() {
    double end = total;
    for (int i = 0; i < weights.length; i++) {
      end += weights[i] == 0 ? 0 : weights[i] * result(i);
    }
    for (int i = 0; i < factors.length && end > 0; i++) {
      end *= factors[i] == 0 ? 1 : 1 - factors[i] + factors[i] * measures.get(i).trait().share(result(i));
    }
    return end;
  }

  private double result(int measure) {
    return collectors.get(measure).result(Math.max(1, steps) / inner.stepsPerSecond());
  }

  private static double[] some(double[] all, int[] places) {
    double[] some = new double[places.length];
    for (int i = 0; i < some.length; i++) {
      some[i] = all[places[i]];
    }
    return some;
  }

  @Override
  public List<Double> traits() {
    var traits = new ArrayList<Double>(both ? inner.traits() : List.of());
    for (int i = 0; i < collectors.size(); i++) {
      traits.add(measures.get(i).trait().share(result(i)));
    }
    return traits;
  }

  @Override
  public void close() {
    inner.close();
  }
}
