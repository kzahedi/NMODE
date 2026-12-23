package nmode.donnington;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A number that describes how a robot has behaved in a trial, made of any of its sensors. Written like {@code Ground
 * contact = share on (contact*) 0..1}; several are separated by semicolons.
 *
 * @param sensors names; a star stands for any text
 * @param from the lowest value on the axis of the picture, and the lowest class
 * @param to the highest one
 */
public record Measure(String name, Calculation calculation, List<String> sensors, double from, double to) {
  private static final String NUMBER = "(-?[0-9.]+(?:[eE]-?[0-9]+)?)";
  private static final Pattern FORM =
      Pattern.compile("([^=]+)=([^(]+)\\((.*)\\)\\s*(?:" + NUMBER + "\\s*\\.\\.\\s*" + NUMBER + ")?");

  public Measure {
    name = name.strip();
    sensors = sensors.stream().map(String::strip).toList();
    if (name.isEmpty() || !name.matches("[^=;,:()]+")) {
      throw new IllegalArgumentException("a measure needs a name without = ; , : and brackets");
    }
    if (sensors.isEmpty() || sensors.stream().anyMatch(String::isEmpty)) {
      throw new IllegalArgumentException("\"" + name + "\" needs a sensor");
    }
    if (!(from < to)) {
      throw new IllegalArgumentException("\"" + name + "\": the range must go from a lower to a higher number");
    }
  }

  /** Empty if the text is. Throws an exception that says what is wrong. */
  public static List<Measure> parse(String text) {
    var all = new ArrayList<Measure>();
    var names = new HashSet<String>();
    for (String part : text.split(";")) {
      if (part.isBlank()) {
        continue;
      }
      Measure one = one(part.strip());
      if (!names.add(one.name)) {
        throw new IllegalArgumentException("two measures have the name \"" + one.name + "\"");
      }
      all.add(one);
    }
    return all;
  }

  private static Measure one(String text) {
    var parts = FORM.matcher(text);
    if (!parts.matches()) {
      throw new IllegalArgumentException("\"" + text + "\" should be like: Name = share on (sensor, sensor) 0..1");
    }
    Calculation calculation = Calculation.named(parts.group(2).strip().toLowerCase(Locale.ROOT));
    double from = calculation == Calculation.TOGETHER ? -1 : 0;
    double to = 1;
    if (parts.group(4) != null) {
      try {
        from = Double.parseDouble(parts.group(4));
        to = Double.parseDouble(parts.group(5));
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("\"" + text + "\" has a range that is no number", e);
      }
    }
    return new Measure(parts.group(1), calculation, List.of(parts.group(3).split(",", -1)), from, to);
  }

  public static String text(List<Measure> all) {
    return String.join("; ", all.stream().map(Measure::toString).toList());
  }

  @Override
  public String toString() {
    return "%s = %s (%s) %s..%s".formatted(name, calculation.label(), String.join(", ", sensors), plain(from), plain(to));
  }

  private static String plain(double value) {
    return value == Math.rint(value) && Math.abs(value) < 1e15 ? Long.toString((long) value) : Double.toString(value);
  }

  Trait trait() {
    return new Trait(name, from, to, false);
  }

  /** The places of the sensors in the list, each once. */
  int[] find(List<Channel> channels) {
    var found = new ArrayList<Integer>();
    for (String wanted : sensors) {
      Pattern pattern = Pattern.compile(String.join(".*", List.of(wanted.split("\\*", -1)).stream().map(Pattern::quote).toList()));
      boolean known = false;
      for (int i = 0; i < channels.size(); i++) {
        if (pattern.matcher(channels.get(i).name()).matches()) {
          known = true;
          if (!found.contains(i)) {
            found.add(i);
          }
        }
      }
      if (!known) {
        throw new IllegalArgumentException(
            "measures: the robot has no sensor \"%s\". Known: %s".formatted(
                wanted, channels.stream().map(Channel::name).toList()));
      }
    }
    return found.stream().mapToInt(i -> i).toArray();
  }
}
