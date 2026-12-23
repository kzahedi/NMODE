package nmode.windsor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Lets another program on this computer use the window. It writes one command per line at the end of a file:
 *
 * <ul>
 *   <li>{@code select <run>}: a run in the list, by the name of its folder
 *   <li>{@code open <folder>}: a run from anywhere
 *   <li>{@code best}: follows the best individual
 *   <li>{@code pick <id>}: someone in the latest generation
 *   <li>{@code evolve}, {@code run}, {@code analyse}: the view
 *   <li>{@code settings <file>}: a new experiment with the settings in this config.json
 *   <li>{@code plan}: opens the plan of the modules in the new experiment
 *   <li>{@code ways}: shows how the individuals of the run move
 *   <li>{@code continue}: goes on with the evolution of the run, or pauses it
 *   <li>{@code picture <file>}: writes what the window shows as PNG
 * </ul>
 *
 * <p>What was in the file before the window opened does not count. Only for the thread of the window.
 */
final class Remote {
  private final Path file;
  private final Session session;
  private final Consumer<Path> picture;
  private long read;

  Remote(Path file, Session session, Consumer<Path> picture) throws IOException {
    this.file = file;
    this.session = session;
    this.picture = picture;
    if (!Files.exists(file)) {
      Files.createFile(file);
    }
    read = Files.size(file);
  }

  /** Does what is new in the file. A line without an end is still being written. */
  void look() {
    String text;
    try (var in = Files.newInputStream(file)) {
      in.skipNBytes(read);
      text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      return; // Perhaps next time.
    }
    int end = text.lastIndexOf('\n') + 1;
    read += text.substring(0, end).getBytes(StandardCharsets.UTF_8).length;
    text.substring(0, end).lines().map(String::strip).filter(l -> !l.isEmpty()).forEach(this::obey);
  }

  private void obey(String line) {
    String[] words = line.split("\\s+", 2);
    String rest = words.length > 1 ? words[1] : "";
    try {
      switch (words[0]) {
        case "select" -> session.select(
            session.items.stream()
                .filter(i -> i.path.getFileName().toString().equals(rest))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("there is no run " + rest)));
        case "open" -> session.openRun(Path.of(rest));
        case "best" -> session.follow.set(true);
        case "pick" -> {
          long id = Long.parseLong(rest);
          var latest = session.run() == null ? List.<nmode.wallingford.RunFolder.Entry>of() : session.run().latest();
          session.pick(
              latest.stream()
                  .filter(e -> e.id() == id)
                  .findFirst()
                  .orElseThrow(() -> new IllegalArgumentException("individual " + id + " is not in the latest generation")));
        }
        case "evolve", "run", "analyse" -> {
          Session.Mode mode = Session.Mode.valueOf(words[0].toUpperCase(Locale.ROOT));
          if (mode == Session.Mode.EVOLVE) {
            session.mode.set(mode);
          } else {
            session.openPick(mode);
          }
        }
        case "settings" -> session.like(Path.of(rest));
        case "ways" -> session.showWays.run();
        case "continue" -> session.toggle.run();
        case "plan" -> session.openPlan.run();
        case "picture" -> picture.accept(Path.of(rest));
        default -> throw new IllegalArgumentException("unknown command");
      }
    } catch (IllegalArgumentException e) {
      session.say("Remote control, \"%s\": %s".formatted(line, e.getMessage()));
    }
  }
}
