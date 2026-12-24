package nmode.windsor;

import nmode.wallingford.Generation;
import nmode.wallingford.Individual;
import nmode.wallingford.RunFolder.Entry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * What the plots need of a run, in little memory however long the run gets. The best and the mean are kept for every
 * generation. The dots are kept for at most {@value #MAX_SLICES} generations: when there are more, every second one is
 * dropped, again and again. Of everyone who ever lived only the parents and the generation of birth are kept, so that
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

  /** A curve; {@code x} counts generations. */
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
  /** The second parents, or -1. */
  private int[] mates = none(256);
  private int[] born = new int[256];
  /** As of the last generation of each individual. */
  private float[] fitness = new float[256];

  static List<Entry> entries(Generation generation) {
    var all = new ArrayList<Entry>(generation.individuals().size());
    for (Individual i : generation.individuals()) {
      all.add(Entry.of(generation.number(), i));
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
      int[] more = none(size);
      System.arraycopy(mates, 0, more, 0, mates.length);
      mates = more;
      born = Arrays.copyOf(born, size);
      fitness = Arrays.copyOf(fitness, size);
    }
    parents[id] = (int) e.parent();
    mates[id] = (int) e.mate();
    born[id] = e.born();
    fitness[id] = (float) e.fitness();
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

  /** The value of the fittest. If there are too many generations, the best fitness of each bucket. */
  synchronized Curve best(Measure m, int buckets) {
    return thin(curves[BEST + m.ordinal()], buckets, m == Measure.FITNESS);
  }

  /** The mean of everyone. If there are too many generations, the average of each bucket. */
  synchronized Curve mean(Measure m, int buckets) {
    return thin(curves[MEAN + m.ordinal()], buckets, false);
  }

  /** One value per bucket: the highest, so that no peak disappears, or the average. */
  private Curve thin(double[] values, int buckets, boolean highest) {
    int size = Math.min(generations, buckets);
    double[] x = new double[size];
    double[] y = new double[size];
    int n = 0;
    for (int b = 0; b < size; b++) {
      int from = (int) ((long) b * generations / size);
      int to = (int) ((b + 1L) * generations / size);
      double sum = 0;
      double max = Double.NEGATIVE_INFINITY;
      int count = 0;
      for (int i = from; i < to; i++) {
        if (Double.isFinite(values[i])) {
          sum += values[i];
          max = Math.max(max, values[i]);
          count++;
        }
      }
      if (count > 0) {
        x[n] = to;
        y[n++] = highest ? max : sum / count;
      }
    }
    return new Curve(Arrays.copyOf(x, n), Arrays.copyOf(y, n));
  }

  /**
   * The way back from someone to the beginning, the latest point first: the individual itself, then its parent and so
   * on, at every generation whose dots are still there.
   */
  synchronized List<Point> ancestors(Entry of) {
    var way = new ArrayList<Point>();
    way.add(new Point(of, true));
    long id = of.id();
    long before = id;
    for (int i = slices.size() - 1; i >= 0; i--) {
      Slice slice = slices.get(i);
      if (slice.generation() >= of.generation()) {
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

  /**
   * Someone in the family tree.
   *
   * @param last the generation up to which the line is drawn: now, or that of the last child
   * @param parentRow the place of the parent in the list, or -1
   * @param mateRow the place of the second parent in the list, or -1
   */
  record Relative(long id, int born, int last, double fitness, boolean living, int parentRow, int mateRow) {}

  /** @param everyone in an order in which no line crosses another one, except those from second parents */
  record Family(List<Relative> everyone, int generations) {
    Family {
      everyone = List.copyOf(everyone);
    }

    /** From how many individuals the living ones come that were there so many generations ago. */
    int linesBefore(int ago) {
      var found = new HashSet<Integer>();
      var seen = new HashSet<Integer>();
      var waiting = new ArrayDeque<Integer>();
      for (int row = 0; row < everyone.size(); row++) {
        if (everyone.get(row).living()) {
          waiting.push(row);
        }
      }
      while (!waiting.isEmpty()) {
        int row = waiting.pop();
        Relative r = everyone.get(row);
        if (r.born() <= Math.max(0, generations - ago) || r.parentRow() < 0) {
          found.add(row);
        } else if (seen.add(row)) {
          waiting.push(r.parentRow());
          if (r.mateRow() >= 0) {
            waiting.push(r.mateRow());
          }
        }
      }
      return found.size();
    }

    int crossovers() {
      return (int) everyone.stream().filter(r -> r.mateRow() >= 0).count();
    }
  }

  /** The ancestors of those who have children in the next generation, through both parents. */
  synchronized Family family(List<Entry> now) {
    var living = new HashSet<Integer>();
    now.stream().filter(e -> e.offspring() > 0).forEach(e -> living.add(Math.toIntExact(e.id())));
    var children = new HashMap<Integer, List<Integer>>();
    var lastMating = new HashMap<Integer, Integer>();
    var known = new HashSet<Integer>(living);
    var roots = new ArrayList<Integer>();
    var search = new ArrayDeque<Integer>(living);
    while (!search.isEmpty()) {
      int id = search.pop();
      if (exists(parents[id])) {
        children.computeIfAbsent(parents[id], p -> new ArrayList<>()).add(id);
        if (known.add(parents[id])) {
          search.push(parents[id]);
        }
      } else {
        roots.add(id);
      }
      if (exists(mates[id])) {
        lastMating.merge(mates[id], born[id], Math::max);
        if (known.add(mates[id])) {
          search.push(mates[id]);
        }
      }
    }
    var all = new ArrayList<Relative>();
    var rows = new HashMap<Integer, Integer>();
    var waiting = new ArrayDeque<int[]>(); // Someone and the row of the parent.
    roots.forEach(root -> waiting.push(new int[] {root, -1}));
    while (!waiting.isEmpty()) {
      int[] next = waiting.pop();
      int id = next[0];
      List<Integer> own = children.getOrDefault(id, new ArrayList<>());
      // The youngest one comes off the stack first and is next to the parent. Then no line crosses another one.
      own.sort(Comparator.comparingInt((Integer i) -> born[i]).thenComparing(i -> i));
      int last = Math.max(own.isEmpty() ? born[id] : born[own.getLast()], lastMating.getOrDefault(id, 0));
      int row = all.size();
      rows.put(id, row);
      all.add(
          new Relative(
              id, Math.max(0, born[id]), living.contains(id) ? generations : last, fitness[id], living.contains(id),
              next[1], -1));
      own.forEach(child -> waiting.push(new int[] {child, row}));
    }
    all.replaceAll(
        r -> {
          int mate = mates[(int) r.id()];
          return exists(mate)
              ? new Relative(r.id(), r.born(), r.last(), r.fitness(), r.living(), r.parentRow(), rows.get(mate)) : r;
        });
    return new Family(all, generations);
  }

  private static int[] none(int size) {
    var all = new int[size];
    Arrays.fill(all, -1);
    return all;
  }

  private boolean exists(int id) {
    return id >= 0 && id < parents.length;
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
