package nmode.windsor;

import nmode.donnington.Task;
import nmode.donnington.Values;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Locale;

/** Names, numbers and messages as people read them. */
final class Words {
  private Words() {}

  /** "weightStep" becomes "Weight step". */
  static String label(String name) {
    String spaced = name.replace('-', ' ').replace('_', ' ').replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ");
    return spaced.isEmpty() ? "" : first(spaced.toLowerCase(Locale.ROOT));
  }

  private static String first(String text) {
    return Character.toUpperCase(text.charAt(0)) + text.substring(1);
  }

  /** What is balanced or driven, for example "Pole, 2 segments, without speeds". */
  static String task(Task task, Values settings) {
    var words = new StringBuilder(label(task.name()));
    var all = settings.asMap();
    if (all.containsKey("segments")) {
      words.append(", ").append(count(settings.whole("segments"), "segment"));
    }
    if ("false".equals(all.get("speeds"))) {
      words.append(", without speeds");
    }
    return words.toString();
  }

  /** The folder of a run as a name: "run-12" becomes "Run 12", everything else stays. */
  static String run(Path folder) {
    String name = folder.getFileName().toString();
    return name.matches("run-\\d+") ? label(name) : name;
  }

  /** Where a rate per second is on an axis that never ends, see the traits of walking robots. */
  static double shareOfRate(double rate) {
    return rate / (rate + 0.5);
  }

  static double rateOfShare(double share) {
    return 0.5 * share / Math.max(1e-9, 1 - share);
  }

  static String count(long number, String what) {
    return number + " " + what + (number == 1 ? "" : "s");
  }

  /** With this many digits and a real minus sign. */
  static String number(double value, int digits) {
    if (!Double.isFinite(value)) {
      return "none";
    }
    String text = String.format(Locale.ROOT, "%." + digits + "f", value);
    return text.matches("-0(\\.0*)?") ? text.substring(1) : text.replace('-', '\u2212');
  }

  /** The exact number for a text field, without an exponent if that is not too long. */
  static String exact(double value) {
    String text = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    return text.length() > 14 ? Double.toString(value) : text;
  }

  /** What went wrong, in one sentence. */
  static String problem(Throwable e) {
    String message = e.getMessage();
    return switch (e) {
      case NoSuchFileException _ -> "There is no file " + message;
      case AccessDeniedException _ -> "No permission for " + message;
      case FileAlreadyExistsException _ -> message + " exists already";
      case FileSystemException f when f.getReason() == null -> "Could not use the file " + message;
      case OutOfMemoryError _ -> "There is not enough memory";
      case IOException _ when message == null -> "Could not read or write a file";
      default -> message == null || message.isBlank() ? "Unexpected problem: " + e.getClass().getSimpleName() : message;
    };
  }

  /** The name of a learning rule for people. The files keep the spelling of the original ISEE. */
  static String rule(String name) {
    return name.equals("__Emtpy") ? "Empty" : name;
  }
}
