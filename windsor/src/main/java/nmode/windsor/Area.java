package nmode.windsor;

import nmode.brightwell.Bifurcation;
import nmode.brightwell.Liapunov;
import nmode.brightwell.ReturnMap;
import nmode.brightwell.Transient;
import nmode.windsor.Plan.Span;
import java.util.Arrays;
import java.util.stream.DoubleStream;

/** A rectangle of a drawing and the values that its sides stand for. */
record Area(double left, double top, double width, double height, Span x, Span y) {
  double px(double value) {
    return left + (value - x.from()) / x.size() * width;
  }

  double py(double value) {
    return top + height - (value - y.from()) / y.size() * height;
  }

  double x(double px) {
    return x.from() + (px - left) / width * x.size();
  }

  double y(double py) {
    return y.from() + (top + height - py) / height * y.size();
  }

  boolean contains(double px, double py) {
    return px >= left && px <= left + width && py >= top && py <= top + height;
  }

  /** The nearest place inside. */
  double insideX(double px) {
    return Math.clamp(px, left, left + width);
  }

  double insideY(double py) {
    return Math.clamp(py, top, top + height);
  }

  /** What the horizontal axis of a result shows. */
  static Span spanX(Outcome outcome) {
    Plan plan = outcome.plan();
    if (plan.viewX() != null) {
      return plan.viewX();
    }
    return switch (outcome.data()) {
      case Transient t -> new Span(0, t.values()[0].length - 1);
      case ReturnMap r -> around(plan.neuron() == plan.other() ? both(r) : Arrays.stream(r.x()));
      default -> plan.rangeX();
    };
  }

  /** The same for the vertical one. From 0 to 1 if it has no meaning. */
  static Span spanY(Outcome outcome) {
    Plan plan = outcome.plan();
    if (plan.viewY() != null) {
      return plan.viewY();
    }
    return switch (outcome.data()) {
      case Bifurcation b -> around(Arrays.stream(b.values()[0]).flatMapToDouble(Arrays::stream));
      case ReturnMap r -> around(plan.neuron() == plan.other() ? both(r) : Arrays.stream(r.y()));
      case Liapunov l -> exponents(l);
      default -> plan.tool().isMap() && plan.y() != null ? plan.rangeY() : new Span(0, 1);
    };
  }

  private static DoubleStream both(ReturnMap r) {
    return DoubleStream.concat(Arrays.stream(r.x()), Arrays.stream(r.y()));
  }

  /** A little more than these values need. */
  private static Span around(DoubleStream values) {
    var range = values.filter(Double::isFinite).summaryStatistics();
    if (range.getCount() == 0) {
      return new Span(-1, 1);
    }
    double margin = Math.max(0.04 * (range.getMax() - range.getMin()), 1e-3 + 1e-3 * Math.abs(range.getMax()));
    return new Span(range.getMin() - margin, range.getMax() + margin);
  }

  /** The largest exponent decides, so the others may leave the picture at the bottom. */
  private static Span exponents(Liapunov l) {
    var largest = Arrays.stream(l.exponents()).mapToDouble(e -> e[0]).summaryStatistics();
    double high = Math.max(0.1, largest.getMax() * 1.1);
    double low = largest.getMax() < -3 ? largest.getMin() * 1.1 : Math.max(-3, largest.getMin() * 1.1);
    return new Span(Math.min(low, -0.2), high);
  }
}
