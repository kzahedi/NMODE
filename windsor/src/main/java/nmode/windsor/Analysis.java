package nmode.windsor;

import nmode.brightwell.Monitor;
import nmode.cholsey.Genome;
import nmode.windsor.Plan.Span;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * What Analyse shows, without its view: the tool, its settings and the result. Each tool keeps its settings as long as
 * the network has the same structure. Only for the thread of the window.
 */
final class Analysis implements AutoCloseable {
  private static final int COARSE = 8;
  /** Below this many points there is nothing to gain from a rough picture. */
  private static final int MANY = 80;

  final ObjectProperty<Tool> tool = new SimpleObjectProperty<>(Tool.BIFURCATION);
  /** The settings of the present tool, or null until there are some. */
  final ObjectProperty<Plan> plan = new SimpleObjectProperty<>();
  /** The newest result of the present tool, or null. While something new is calculated, this is the old one. */
  final ObjectProperty<Outcome> outcome = new SimpleObjectProperty<>();
  final StringProperty problem = new SimpleStringProperty("");
  /** Whether there is a larger picture to go back to. */
  final BooleanProperty zoomed = new SimpleBooleanProperty();

  private final Calculator calculator;
  private final Map<Tool, Plan> plans = new EnumMap<>(Tool.class);
  private final Map<Tool, Outcome> outcomes = new EnumMap<>(Tool.class);
  private final Map<Tool, Deque<Plan>> larger = new EnumMap<>(Tool.class);
  private Genome original;
  private Genome genome;

  Analysis(int threads, Executor window) {
    calculator = new Calculator(threads, window);
    tool.addListener((o, a, b) -> show());
  }

  Calculator calculator() {
    return calculator;
  }

  /** Whether the outcome is complete and belongs to the present settings. */
  boolean finished() {
    Outcome there = outcome.get();
    return there != null && !there.coarse() && there.plan().equals(plan.get()) && !calculator.busy().get();
  }

  Genome genome() {
    return genome;
  }

  /**
   * Analyses this network.
   *
   * @param of the network before it was changed by hand. As long as it is the same one, the settings stay.
   */
  void open(Genome now, Genome of) {
    if (now.equals(genome) && of.equals(original)) {
      return;
    }
    if (of.equals(original)) {
      plans.replaceAll((t, p) -> p.with(now));
      larger.replaceAll((t, all) -> all.stream().map(p -> p.with(now)).collect(Collectors.toCollection(ArrayDeque::new)));
    } else {
      plans.clear();
      larger.clear();
    }
    outcomes.clear();
    genome = now;
    original = of;
    show();
  }

  private void show() {
    if (genome == null) {
      return;
    }
    Tool now = tool.get();
    Plan known = plans.computeIfAbsent(now, this::fromRelated);
    plan.set(known);
    zoomed.set(larger.containsKey(now) && !larger.get(now).isEmpty());
    Outcome there = known == null ? null : find(known);
    outcome.set(there);
    if (there == null || there.coarse()) {
      calculate(known);
    } else {
      calculator.cancel();
      problem.set("");
    }
  }

  /** Tools that belong together begin with the same settings. */
  private Plan fromRelated(Tool wanted) {
    Tool related =
        switch (wanted) {
          case BIFURCATION -> Tool.LIAPUNOV;
          case LIAPUNOV -> Tool.BIFURCATION;
          case BASINS -> Tool.SETTLING;
          case SETTLING -> Tool.BASINS;
          default -> null;
        };
    Plan there = related == null ? null : plans.get(related);
    if (there == null) {
      return null;
    }
    // Basins share their result, so they must stay as they are. Exponents cost far more than outputs.
    return wanted.isMap() ? there.as(wanted) : Suggest.affordable(there.as(wanted));
  }

  private Outcome find(Plan wanted) {
    for (Outcome each : outcomes.values()) {
      if (each.plan().sameNumbers(wanted)) {
        return new Outcome(wanted, each.data(), each.coarse());
      }
    }
    return null;
  }

  /** New settings, for the present tool. */
  void change(Plan next) {
    if (next.equals(plan.get())) {
      return;
    }
    plans.put(next.tool(), next);
    plan.set(next);
    Outcome there = find(next);
    if (there != null && !there.coarse()) {
      calculator.cancel();
      keep(there);
    } else {
      calculate(next);
    }
  }

  /** Varies something else, in a range that suits it. */
  void vary(Variable x, Variable y) {
    Plan now = plan.get();
    Plan next = now;
    if (!java.util.Objects.equals(x, now.x())) {
      next = now.tool() == Tool.TRANSIENTS ? next.withX(x) : next.withX(x, Suggest.range(genome, x));
    }
    if (!java.util.Objects.equals(y, now.y())) {
      next = next.withY(y, Suggest.range(genome, y));
    }
    forgetLarger();
    change(next);
  }

  private void forgetLarger() {
    larger.remove(tool.get());
    zoomed.set(false);
  }

  /** Shows only this part, with as many points as before. Null for an axis stays as it is. */
  void zoom(Span x, Span y) {
    Plan now = plan.get();
    larger.computeIfAbsent(now.tool(), t -> new ArrayDeque<>()).push(now);
    zoomed.set(true);
    change(zoomed(now, x, y));
  }

  static Plan zoomed(Plan plan, Span x, Span y) {
    Plan next = plan;
    Span viewX = plan.viewX();
    Span viewY = plan.viewY();
    if (x != null && !plan.tool().kindsX().isEmpty()) {
      next = next.with("fromX", x.from()).with("toX", x.to());
    } else if (x != null) {
      viewX = x;
    }
    if (y != null && plan.tool().isMap() && plan.y() != null) {
      next = next.with("fromY", y.from()).with("toY", y.to());
    } else if (y != null) {
      viewY = y;
    }
    if (plan.tool() == Tool.RETURN_MAP && plan.values().whole("warmUp") > 0) {
      // Fewer of the points are inside, so more are needed.
      next = next.with("steps", Math.min(200_000, plan.values().whole("steps") * 4));
    }
    return next.withView(viewX, viewY);
  }

  /** Back to the picture before the last {@link #zoom}. */
  void back() {
    Deque<Plan> all = larger.get(tool.get());
    if (all != null && !all.isEmpty()) {
      Plan before = all.pop();
      zoomed.set(!all.isEmpty());
      change(before);
    }
  }

  /** The first settings again. */
  void reset() {
    plans.remove(tool.get());
    forgetLarger();
    plan.set(null);
    calculate(null);
  }

  void cancel() {
    calculator.cancel();
  }

  /** The same once more, after it was cancelled. */
  void again() {
    calculate(plan.get());
  }

  /** @param given null to look for good settings first */
  private void calculate(Plan given) {
    Tool now = tool.get();
    Genome of = genome;
    problem.set("");
    calculator.start(
        (monitor, show) -> {
          Plan next = given == null ? Suggest.first(of, now, monitor) : given;
          if (given == null) {
            show.accept(
                () -> {
                  plans.put(now, next);
                  plan.set(next);
                });
          }
          if (coarseFirst(next)) {
            Object quick = next.calculate(COARSE, silent(monitor));
            show.accept(() -> keep(new Outcome(next, quick, true)));
          }
          Object full = next.calculate(1, monitor);
          show.accept(() -> keep(new Outcome(next, full, false)));
        },
        why -> {
          outcomes.remove(now);
          outcome.set(null);
          problem.set(why);
        });
  }

  private void keep(Outcome next) {
    outcomes.put(next.plan().tool(), next);
    outcome.set(next);
  }

  private static boolean coarseFirst(Plan plan) {
    boolean each = plan.tool().isMap() || plan.tool() == Tool.LIAPUNOV && plan.sweep() == nmode.brightwell.Sweep.RESTART;
    return each && plan.values().whole("points") >= MANY;
  }

  /** The rough picture has no progress of its own. */
  private static Monitor silent(Monitor monitor) {
    return new Monitor() {
      @Override
      public boolean cancelled() {
        return monitor.cancelled();
      }
    };
  }

  @Override
  public void close() {
    calculator.close();
  }
}
