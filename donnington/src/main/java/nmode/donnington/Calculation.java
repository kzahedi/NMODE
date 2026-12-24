package nmode.donnington;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/** What a {@link Measure} makes of the values of its sensors during a trial. With several sensors, mostly the mean. */
public enum Calculation {
  AVERAGE("average", "The mean value", () -> new Each() {
    @Override
    double of(Track t, double seconds) {
      return t.mean;
    }
  }),
  SHARE_ON("share on", "The share of the time in which a sensor is above 0.5, for example a contact", () -> new Each() {
    @Override
    double of(Track t, double seconds) {
      return t.on / (double) Math.max(1, t.count);
    }
  }),
  TIMES_ON("times on", "How often per second a sensor goes above 0.5, for example a foot that touches the ground",
      () -> new Each() {
        @Override
        double of(Track t, double seconds) {
          return t.switches / seconds;
        }
      }),
  TURNS("turns", "How often per second a value turns from rising to falling or back", () -> new Each() {
    @Override
    double of(Track t, double seconds) {
      return t.turns / seconds;
    }
  }),
  SPEED("speed", "How much a value changes per second, up or down", () -> new Each() {
    @Override
    double of(Track t, double seconds) {
      return t.way / seconds;
    }
  }),
  RANGE("range", "From the lowest to the highest value", () -> new Each() {
    @Override
    double of(Track t, double seconds) {
      return t.high - t.low;
    }
  }),
  SPREAD("spread", "How far the values are from their mean (standard deviation)", () -> new Each() {
    @Override
    double of(Track t, double seconds) {
      return Math.sqrt(t.squares / Math.max(1, t.count));
    }
  }),
  CHANGE("change", "The value at the end minus the one at the start, for example the way along one axis",
      () -> new Each() {
        @Override
        double of(Track t, double seconds) {
          return t.last - t.start;
        }
      }),
  DISTANCE("distance", "How far from the start the end is; the sensors are the axes, for example x and y", () -> new Place(false)),
  MEAN_DISTANCE("mean distance", "The distance from the start, on average over the trial", () -> new Place(true)),
  RHYTHM("rhythm", "How evenly a value rises and falls: 1 like a sine, 0 like noise or not at all", Rhythms::new),
  ENTROPY("entropy", "How evenly a sensor uses its whole range: 0 always the same value, 1 all values equally often",
      Entropy::new),
  TOGETHER("together", "Whether several sensors move together: 1 together, 0 unrelated, below 0 against each other",
      Together::new);

  /** Collects the values of one trial. */
  interface Collector {
    /** @param start the values at the start of the trial */
    void start(double[] start, List<Channel> channels, double stepsPerSecond);

    void add(double[] values);

    double result(double seconds);
  }

  private final String label;
  private final String description;
  private final Supplier<Collector> collector;

  Calculation(String label, String description, Supplier<Collector> collector) {
    this.label = label;
    this.description = description;
    this.collector = collector;
  }

  public String label() {
    return label;
  }

  /** One short sentence. */
  public String description() {
    return description;
  }

  Collector collector() {
    return collector.get();
  }

  static Calculation named(String label) {
    for (Calculation c : values()) {
      if (c.label.equals(label)) {
        return c;
      }
    }
    throw new IllegalArgumentException(
        "no calculation \"%s\". Known: %s".formatted(
            label, String.join(", ", Arrays.stream(values()).map(Calculation::label).toList())));
  }

  /** One sensor. */
  private static final class Track {
    /** A turn counts only after the value has gone back by this much, so that noise has no turns. */
    private static final double TURN = 0.02;

    final double start;
    int count;
    double mean;
    double squares;
    double low;
    double high;
    double last;
    double way;
    int on;
    int switches;
    int turns;
    private double extreme;
    private int direction;

    Track(double start) {
      this.start = start;
      last = start;
      low = start;
      high = start;
      extreme = start;
    }

    void add(double value) {
      count++;
      double difference = value - mean;
      mean += difference / count;
      squares += difference * (value - mean);
      low = Math.min(low, value);
      high = Math.max(high, value);
      way += Math.abs(value - last);
      if (value > 0.5) {
        on++;
        if (last <= 0.5) {
          switches++;
        }
      }
      double from = value - extreme;
      if (direction == 0 ? Math.abs(from) >= TURN : from * direction <= -TURN) {
        turns += direction == 0 ? 0 : 1;
        direction = from > 0 ? 1 : -1;
        extreme = value;
      } else if (from * direction > 0) {
        extreme = value;
      }
      last = value;
    }
  }

  /** The mean over the sensors. */
  private abstract static class Each implements Collector {
    private Track[] tracks;

    abstract double of(Track t, double seconds);

    @Override
    public void start(double[] start, List<Channel> channels, double stepsPerSecond) {
      tracks = Arrays.stream(start).mapToObj(Track::new).toArray(Track[]::new);
    }

    @Override
    public void add(double[] values) {
      for (int i = 0; i < values.length; i++) {
        tracks[i].add(values[i]);
      }
    }

    @Override
    public double result(double seconds) {
      return Arrays.stream(tracks).mapToDouble(t -> of(t, seconds)).average().orElse(0);
    }
  }

  private static final class Place implements Collector {
    private final boolean mean;
    private double[] start;
    private double now;
    private double sum;
    private int count;

    Place(boolean mean) {
      this.mean = mean;
    }

    @Override
    public void start(double[] values, List<Channel> channels, double stepsPerSecond) {
      start = values;
    }

    @Override
    public void add(double[] values) {
      double squares = 0;
      for (int i = 0; i < values.length; i++) {
        squares += (values[i] - start[i]) * (values[i] - start[i]);
      }
      now = Math.sqrt(squares);
      sum += now;
      count++;
    }

    @Override
    public double result(double seconds) {
      return mean ? sum / Math.max(1, count) : now;
    }
  }

  private static final class Rhythms implements Collector {
    private Rhythm[] rhythms;

    @Override
    public void start(double[] start, List<Channel> channels, double stepsPerSecond) {
      rhythms = new Rhythm[start.length];
      Arrays.setAll(rhythms, i -> new Rhythm(stepsPerSecond));
    }

    @Override
    public void add(double[] values) {
      for (int i = 0; i < values.length; i++) {
        rhythms[i].add(values[i]);
      }
    }

    @Override
    public double result(double seconds) {
      return Arrays.stream(rhythms).mapToDouble(Rhythm::evenness).average().orElse(0);
    }
  }

  private static final class Entropy implements Collector {
    private static final int BINS = 30;
    /** A sensor with a wider range than this has no real limits, for example a position. */
    private static final double WIDEST = 10_000;

    private List<Channel> sensors;
    private int[][] bins;
    private int count;

    @Override
    public void start(double[] start, List<Channel> channels, double stepsPerSecond) {
      for (Channel c : channels) {
        if (c.max() - c.min() > WIDEST) {
          throw new IllegalArgumentException("the entropy of \"" + c.name() + "\" is not possible, because it has no limits");
        }
      }
      sensors = channels;
      bins = new int[start.length][BINS];
    }

    @Override
    public void add(double[] values) {
      for (int i = 0; i < values.length; i++) {
        double share = (sensors.get(i).toUnit(values[i]) + 1) / 2;
        bins[i][(int) Math.clamp(share * BINS, 0, BINS - 1)]++;
      }
      count++;
    }

    @Override
    public double result(double seconds) {
      double all = 0;
      for (int[] sensor : bins) {
        for (int n : sensor) {
          double p = n / (double) Math.max(1, count);
          all -= p > 0 ? p * Math.log(p) : 0;
        }
      }
      return all / bins.length / Math.log(BINS);
    }
  }

  private static final class Together implements Collector {
    private double[] mean;
    private double[][] products;
    private int count;

    @Override
    public void start(double[] start, List<Channel> channels, double stepsPerSecond) {
      if (start.length < 2) {
        throw new IllegalArgumentException("together needs at least two sensors");
      }
      mean = new double[start.length];
      products = new double[start.length][start.length];
    }

    @Override
    public void add(double[] values) {
      count++;
      double[] before = new double[values.length];
      for (int i = 0; i < values.length; i++) {
        before[i] = values[i] - mean[i];
        mean[i] += before[i] / count;
      }
      for (int i = 0; i < values.length; i++) {
        for (int j = 0; j <= i; j++) {
          products[i][j] += before[i] * (values[j] - mean[j]);
        }
      }
    }

    @Override
    public double result(double seconds) {
      double sum = 0;
      int pairs = 0;
      for (int i = 0; i < mean.length; i++) {
        for (int j = 0; j < i; j++) {
          double both = products[i][i] * products[j][j];
          // A sensor that does not move goes with none.
          sum += both < 1e-18 ? 0 : products[i][j] / Math.sqrt(both);
          pairs++;
        }
      }
      return sum / pairs;
    }
  }
}
