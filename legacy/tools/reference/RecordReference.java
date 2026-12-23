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
    SpecialNetworks.record(folder.resolve("special-networks"));
    PolePhysics.record(folder.resolve("pole"));
    PoleSpecialCases.record(folder.resolve("pole"));
    EvolutionFile.record(folder.resolve("files"));
    LearningRules.record(folder.resolve("learning-rules"));
    Exports.record(folder.resolve("networks"), folder.resolve("exports"));
    MutationStep.record(folder.resolve("baseline"));
    out.println("Reference data written to " + folder);
  }
}
