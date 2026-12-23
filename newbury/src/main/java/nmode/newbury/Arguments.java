package nmode.newbury;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Splits a command line into plain words and options. {@code --name value}; {@code --set name=value} may repeat. */
final class Arguments {
  private final Deque<String> words = new ArrayDeque<>();
  private final Map<String, String> options = new LinkedHashMap<>();
  private final Map<String, String> settings = new LinkedHashMap<>();

  Arguments(List<String> all, List<String> known) {
    for (int i = 0; i < all.size(); i++) {
      String word = all.get(i);
      if (!word.startsWith("--")) {
        words.add(word);
        continue;
      }
      String name = word.substring(2);
      if (!known.contains(name)) {
        var shown = new ArrayList<String>();
        known.forEach(k -> shown.add("--" + k));
        throw new UsageException("Unknown option " + word + ". Known here: " + String.join(" ", shown));
      }
      if (i + 1 == all.size()) {
        throw new UsageException("A value is missing after " + word);
      }
      String value = all.get(++i);
      if (name.equals("set")) {
        int equals = value.indexOf('=');
        if (equals < 1) {
          throw new UsageException("--set needs name=value, not " + value);
        }
        settings.put(value.substring(0, equals), value.substring(equals + 1));
      } else if (options.put(name, value) != null) {
        throw new UsageException(word + " is given twice");
      }
    }
  }

  /** The next plain word. */
  String next(String what) {
    if (words.isEmpty()) {
      throw new UsageException("Missing: " + what);
    }
    return words.remove();
  }

  boolean hasNext() {
    return !words.isEmpty();
  }

  void end() {
    if (!words.isEmpty()) {
      throw new UsageException("Not understood: " + String.join(" ", words));
    }
  }

  String text(String name, String standard) {
    return options.getOrDefault(name, standard);
  }

  long whole(String name, long standard) {
    String value = options.get(name);
    if (value == null) {
      return standard;
    }
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException e) {
      throw new UsageException("--" + name + " needs a whole number, not " + value);
    }
  }

  double number(String name, double standard) {
    String value = options.get(name);
    if (value == null) {
      return standard;
    }
    try {
      return Double.parseDouble(value);
    } catch (NumberFormatException e) {
      throw new UsageException("--" + name + " needs a number, not " + value);
    }
  }

  /** All name=value pairs given with --set. */
  Map<String, String> settings() {
    return settings;
  }
}
