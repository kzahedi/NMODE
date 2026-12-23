package nmode.donnington;

/**
 * A setting that a person can change, with everything a window or the command line needs to offer it.
 *
 * @param description one short sentence
 * @param min only for numbers
 * @param max only for numbers
 * @param standard the value if nothing is set
 * @param group a heading for some settings that belong together, or empty
 */
public record Parameter(String name, String description, Kind kind, double min, double max, String standard, String group) {
  public enum Kind {
    NUMBER,
    WHOLE,
    SWITCH,
    TEXT,
    FILE,
    /** See {@link Measure}. */
    MEASURES
  }

  public static Parameter number(String name, String description, double min, double max, double standard) {
    return new Parameter(name, description, Kind.NUMBER, min, max, Double.toString(standard), "");
  }

  public static Parameter whole(String name, String description, long min, long max, long standard) {
    return new Parameter(name, description, Kind.WHOLE, min, max, Long.toString(standard), "");
  }

  public static Parameter onOff(String name, String description, boolean standard) {
    return new Parameter(name, description, Kind.SWITCH, 0, 0, Boolean.toString(standard), "");
  }

  public static Parameter text(String name, String description, String standard) {
    return new Parameter(name, description, Kind.TEXT, 0, 0, standard, "");
  }

  public static Parameter file(String name, String description, String standard) {
    return new Parameter(name, description, Kind.FILE, 0, 0, standard, "");
  }

  static Parameter measures(String name, String description) {
    return new Parameter(name, description, Kind.MEASURES, 0, 0, "", "");
  }

  Parameter in(String newGroup) {
    return new Parameter(name, description, kind, min, max, standard, newGroup);
  }

  /** Throws an exception that says what is wrong with the value, if something is. */
  void check(String value) {
    switch (kind) {
      case NUMBER, WHOLE -> {
        double number;
        try {
          number = kind == Kind.WHOLE ? Long.parseLong(value) : Double.parseDouble(value);
        } catch (NumberFormatException e) {
          throw new IllegalArgumentException(
              "%s must be a %s, not \"%s\"".formatted(name, kind == Kind.WHOLE ? "whole number" : "number", value), e);
        }
        if (!(number >= min && number <= max)) {
          throw new IllegalArgumentException(
              "%s must be from %s to %s, not %s".formatted(name, plain(min), plain(max), value));
        }
      }
      case SWITCH -> {
        if (!value.equals("true") && !value.equals("false")) {
          throw new IllegalArgumentException("%s must be true or false, not \"%s\"".formatted(name, value));
        }
      }
      case MEASURES -> {
        try {
          Measure.parse(value);
        } catch (IllegalArgumentException e) {
          throw new IllegalArgumentException(name + ": " + e.getMessage(), e);
        }
      }
      case TEXT, FILE -> {}
    }
  }

  private static String plain(double number) {
    return number == Math.rint(number) && Math.abs(number) < 1e15 ? Long.toString((long) number) : "" + number;
  }
}
