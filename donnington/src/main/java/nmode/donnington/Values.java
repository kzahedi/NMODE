package nmode.donnington;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Checked values for a list of {@link Parameter}s. Never changes. */
public final class Values {
  private final List<Parameter> parameters;
  private final Map<String, String> values = new LinkedHashMap<>();

  /** Takes the standard value for everything that is not given. Unknown names and wrong values are an error. */
  public Values(List<Parameter> parameters, Map<String, String> given) {
    this.parameters = List.copyOf(parameters);
    for (Parameter p : parameters) {
      String value = given.getOrDefault(p.name(), p.standard());
      p.check(value);
      values.put(p.name(), value);
    }
    for (String name : given.keySet()) {
      if (!values.containsKey(name)) {
        throw new IllegalArgumentException("Unknown setting \"%s\". Known: %s".formatted(name, values.keySet()));
      }
    }
  }

  public List<Parameter> parameters() {
    return parameters;
  }

  public Map<String, String> asMap() {
    return new LinkedHashMap<>(values);
  }

  public Values with(String name, String value) {
    var changed = asMap();
    changed.put(name, value);
    return new Values(parameters, changed);
  }

  public String text(String name) {
    String value = values.get(name);
    if (value == null) {
      throw new IllegalArgumentException("No setting " + name);
    }
    return value;
  }

  public double number(String name) {
    return Double.parseDouble(text(name));
  }

  public int whole(String name) {
    return Math.toIntExact(Long.parseLong(text(name)));
  }

  public boolean on(String name) {
    return Boolean.parseBoolean(text(name));
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Values v && v.values.equals(values);
  }

  @Override
  public int hashCode() {
    return values.hashCode();
  }

  @Override
  public String toString() {
    return values.toString();
  }
}
