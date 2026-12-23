package nmode.cholsey;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

/** Finds the installed learning rules. */
public final class LearningRules {
  private LearningRules() {}

  public static List<LearningRule> all() {
    var rules = new ArrayList<LearningRule>();
    ServiceLoader.load(LearningRule.class, LearningRules.class.getClassLoader()).forEach(rules::add);
    return List.copyOf(rules);
  }

  /** The rule with this name. Spaces around the name do not matter, as in the original ISEE. */
  public static LearningRule named(String name) {
    var names = new ArrayList<String>();
    for (LearningRule rule : all()) {
      if (rule.name().strip().equals(name.strip())) {
        return rule;
      }
      names.add(rule.name());
    }
    throw new IllegalArgumentException("Unknown learning rule \"%s\". Installed: %s".formatted(name, names));
  }
}
