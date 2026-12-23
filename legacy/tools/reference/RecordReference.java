package reference;

import java.io.IOException;
import java.nio.file.Path;

/** Records everything except the baseline. The result is the same on every run. */
public final class RecordReference {

  private RecordReference() {}

  public static void main(String[] args) throws IOException {
    var out = Old.silence();
    Path folder = Path.of(args[0]);
    Networks.record(folder.resolve("networks"));
    PolePhysics.record(folder.resolve("pole"));
    EvolutionFile.record(folder.resolve("files"));
    LearningRules.record(folder.resolve("learning-rules"));
    out.println("Reference data written to " + folder);
  }
}
