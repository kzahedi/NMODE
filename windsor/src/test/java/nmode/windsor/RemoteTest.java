package nmode.windsor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nmode.donnington.Tasks;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RemoteTest {
  @TempDir Path temp;

  @Test
  void obeysCompleteNewLinesOnlyAndReportsWrongOnes() throws Exception {
    Path file = temp.resolve("control");
    Files.writeString(file, "picture old.png\n");
    var pictures = new ArrayList<Path>();
    try (var session = new Session(temp, 1, Tasks::named, Runnable::run)) {
      var remote = new Remote(file, session, pictures::add);
      remote.look();
      assertEquals(List.of(), pictures);

      Files.writeString(file, "picture a b.png\n\npicture c", StandardOpenOption.APPEND);
      remote.look();
      assertEquals(List.of(Path.of("a b.png")), pictures);
      Files.writeString(file, ".png\n", StandardOpenOption.APPEND);
      remote.look();
      remote.look();
      assertEquals(List.of(Path.of("a b.png"), Path.of("c.png")), pictures);

      for (String wrong : List.of("dance", "select nobody", "pick 7", "pick x")) {
        session.message.set("");
        Files.writeString(file, wrong + "\n", StandardOpenOption.APPEND);
        remote.look();
        assertTrue(session.message.get().contains(wrong), session.message.get());
      }
    }
  }
}
