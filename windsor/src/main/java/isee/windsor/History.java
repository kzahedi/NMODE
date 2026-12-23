package isee.windsor;

import isee.wallingford.Generation;
import isee.wallingford.Individual;
import isee.wallingford.RunFolder.Entry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What the plots need of a run, in little memory however long the run gets. The best and the mean are kept for every
 * generation. The dots are kept for at most {@value #MAX_SLICES} generations: when there are more, every second one is
 * dropped, again and again. Of everyone who ever lived only the parent and the generation of birth are kept, so that
 * ancestors can always be followed.
 *
 * <p>Safe for use by several threads: the evolution adds while the window draws.
 */
final class History {
  static final int MAX_SLICES = 600;
  static final int MAX_DOTS = 60_000;
  /** Of a larger generation only some are kept, evenly from the best to the worst. */
  static final int MAX_PER_SLICE = 2_000;

  /** What can be plotted. */
  enum Measure {
    FITNESS("Fitness"),
    NEURONS("Hidden neurons"),
    SYNAPSES("Synapses");

    final String label;

    Measure(String label) {
      this.label = label;
    }

    double of(Entry e) {
      return switch (this) {
        case FITNESS -> e.fitness();
        case NEURONS -> e.hidden();
        case SYNAPSES -> e.synapses();
      };
    }
  }

  /** Everyone in one generation, the best after costs first. */
  record Slice(int generation, List<Entry> everyone) {}

  /** Someone at a point in time. */
  record Point(Entry entry, boolean firstOfAncestor) {}

  /** A curve with at most one low and one high value per bucket; {@code x} counts generations. */
  record Curve(double[] x, double[] y) {}

  private static final int BEST = 0;
  private static final int MEAN = Measure.values().length;

  private final List<Slice> slices = new ArrayList<>();
  private Slice latest;
  private int stride = 1;
  private int dots;

  /** For each measure the value of the fittest, then for each measure the mean, by generation. */
  private final double[][] curves = new double[2 * Measure.values().length][64];
  private final double[] low = new double[Measure.values().length];
  private final double[] high = new double[Measure.values().length];
  private int generations;

  private int[] parents = new int[256];
  private int[] born = new int[256];

  static List<Entry> entries(Generation generation) {
    var all = new ArrayList<Entry>(generation.individuals().size());
    for (Individual i : generation.individuals()) {
      all.add(
          new Entry(
              generation.number(), i.id(), i.parent(), i.born(), i.fitness(), i.afterCosts(), i.offspring(), i.hidden(),
              i.genome().synapses().size()));
    }
    return all;
  }

  /** Highest fitness before costs, as in {@link Generation#fittest}. */
  static Entry fittest(List<Entry> everyone) {
    Entry best = everyone.getFirst();
    for (Entry e : everyone) {
      if (Double.isFinite(e.fitness()) && !(e.fitness() <= best.fitness())) {
        best = e;
      }
    }
    return best;
  }

  /** Adds the next generation. */
  synchronized void add(List<Entry> everyone) {
    int number = everyone.getFirst().generation();
    if (number != generations + 1) {
      throw new IllegalArgumentException("Generation " + number + " cannot follow generation " + generations);
    }
    generations = number;
    for (Entry e : everyone) {
      remember(e);
    }
    Entry best = fittest(everyone);
    for (Measure m : Measure.values()) {
      put(BEST + m.ordinal(), m.of(best));
      double sum = 0;
      int count = 0;
      for (Entry e : everyone) {
        double value = m.of(e);
        if (Double.isFinite(e.fitness())) {
          sum += value;
          count++;
          low[m.ordinal()] = Math.min(low[m.ordinal()], value);
          high[m.ordinal()] = Math.max(high[m.ordinal()], value);
        }
      }
      put(MEAN + m.ordinal(), sum / count);
    }
    if (latest != null && !kept(latest.generation())) {
      dots -= slices.removeLast().everyone().size();
    }
    latest = new Slice(number, some(everyone, best));
    slices.add(latest);
    dots += latest.everyone().size();
    while ((slices.size() > MAX_SLICES || dots > MAX_DOTS) && slices.size() > 2) {
      stride *= 2;
      slices.removeIf(s -> s != latest && !kept(s.generation()));
      dots = slices.stream().mapToInt(s -> s.everyone().size()).sum();
    }
  }

  private boolean kept(int generation) {
    return (generation - 1) % stride == 0;
  }

  private static List<Entry> some(List<Entry> everyone, Entry best) {
    if (everyone.size() <= MAX_PER_SLICE) {
      return List.copyOf(everyone);
    }
    var some = new ArrayList<Entry>(MAX_PER_SLICE);
    some.add(best);
    for (int i = 0; i < MAX_PER_SLICE - 1; i++) {
      Entry e = everyone.get((int) ((long) i * everyone.size() / (MAX_PER_SLICE - 1)));
      if (e != best) {
        some.add(e);
      }
    }
    return some;
  }

  private void remember(Entry e) {
    int id = Math.toIntExact(e.id());
    if (id >= parents.length) {
      int size = (int) Math.min(Integer.MAX_VALUE - 8, Math.max(id + 1L, parents.length * 3L / 2));
      parents = Arrays.copyOf(parents, size);
      born = Arrays.copyOf(born, size);
    }
    parents[id] = (int) e.parent();
    born[id] = e.born();
  }

  private void put(int curve, double value) {
    if (generations > curves[curve].length) {
      curves[curve] = Arrays.copyOf(curves[curve], generations * 3 / 2);
    }
    curves[curve][generations - 1] = value;
  }

  synchronized int generations() {
    return generations;
  }

  /** The generations whose dots are still there, the latest always. */
  synchronized List<Slice> slices() {
    return List.copyOf(slices);
  }

  /** Lowest value of anyone, or 0 if that is lower. */
  synchronized double low(Measure m) {
    return low[m.ordinal()];
  }

  synchronized double high(Measure m) {
    return high[m.ordinal()];
  }

  synchronized Curve best(Measure m, int buckets) {
    return thin(curves[BEST + m.ordinal()], buckets);
  }

  synchronized Curve mean(Measure m, int buckets) {
    return thin(curves[MEAN + m.ordinal()], buckets);
  }

  /** Keeps the lowest and highest value of each bucket, so no peak disappears. */
  private Curve thin(double[] values, int buckets) {
    int size = Math.min(generations, 2 * buckets);
    double[] x = new double[size];
    double[] y = new double[size];
    int n = 0;
    if (generations <= 2 * buckets) {
      for (int i = 0; i < generations; i++) {
        n = keep(x, y, n, i, values[i]);
      }
    } else {
      for (int b = 0; b < buckets; b++) {
        int from = (int) ((long) b * generations / buckets);
        int to = (int) ((b + 1L) * generations / buckets);
        int min = from;
        int max = from;
        for (int i = from; i < to; i++) {
          min = values[i] < values[min] ? i : min;
          max = values[i] > values[max] ? i : max;
        }
        // The last value stays the last, because its label stands beside it.
        int second = b == buckets - 1 ? to - 1 : Math.max(min, max);
        n = keep(x, y, n, Math.min(min, max), values[Math.min(min, max)]);
        n = keep(x, y, n, second, values[second]);
      }
    }
    return new Curve(Arrays.copyOf(x, n), Arrays.copyOf(y, n));
  }

  private static int keep(double[] x, double[] y, int n, int index, double value) {
    if (!Double.isFinite(value) || n > 0 && x[n - 1] == index + 1) {
      return n;
    }
    x[n] = index + 1;
    y[n] = value;
    return n + 1;
  }

  /**
   * The way back from someone to the beginning, the latest point first: the individual itself, then its parent and so
   * on, at every generation whose dots are still there.
   */
  synchronized List<Point> ancestors(Entry of) {
    var way = new ArrayList<Point>();
    Entry start = of;
    int next = slices.size() - 1;
    for (; next >= 0 && slices.get(next).generation() >= of.generation(); next--) {
      Entry later = find(slices.get(next), of.id());
      if (later != null) {
        start = later;
        break;
      }
    }
    way.add(new Point(start, true));
    long id = of.id();
    long before = id;
    for (int i = slices.size() - 1; i >= 0; i--) {
      Slice slice = slices.get(i);
      if (slice.generation() >= start.generation()) {
        continue;
      }
      while (id >= 0 && id < born.length && born[(int) id] > slice.generation()) {
        id = parents[(int) id];
      }
      Entry e = find(slice, id);
      if (e != null) {
        way.add(new Point(e, id != before));
        before = id;
      }
    }
    return way;
  }

  private static Entry find(Slice slice, long id) {
    for (Entry e : slice.everyone()) {
      if (e.id() == id) {
        return e;
      }
    }
    return null;
  }
}
