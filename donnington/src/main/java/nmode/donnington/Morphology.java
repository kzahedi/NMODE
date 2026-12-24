package nmode.donnington;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The conditional mutual information of the next and the present state, given the command: I(W'; W | A). */
final class Morphology extends Experiment.Meter {
  private record Pair(long one, long other) {}

  private record Triple(long next, long before, long command) {}

  private final List<Experiment.Sensor> world;
  private final List<Experiment.Sensor> commands;
  private final int bins;
  private final Map<Triple, Integer> all = new HashMap<>();
  private long before;
  private int count = -1;

  Morphology(List<Experiment.Sensor> world, List<Experiment.Sensor> commands, int bins) {
    if (bins < 2 || bins > 1000 || Math.pow(bins, Math.max(world.size(), commands.size())) > Long.MAX_VALUE) {
      throw new IllegalArgumentException("morphology: not possible with %d bins for so many sensors".formatted(bins));
    }
    for (Experiment.Sensor s : world) {
      if (Setup.withoutLimits(s.channel())) {
        throw new IllegalArgumentException("morphology is not possible with \"" + s.name() + "\", because it has no limits");
      }
    }
    this.world = world;
    this.commands = commands;
    this.bins = bins;
  }

  private long state(List<Experiment.Sensor> of) {
    long state = 0;
    for (Experiment.Sensor s : of) {
      double share = (s.channel().toUnit(s.now()) + 1) / 2;
      state = state * bins + (long) Math.clamp(share * bins, 0, bins - 1);
    }
    return state;
  }

  @Override
  void add() {
    long now = state(world);
    if (count >= 0) {
      // The command came after the state before and led to this one.
      all.merge(new Triple(now, before, state(commands)), 1, Integer::sum);
    }
    count++;
    before = now;
  }

  @Override
  public double value() {
    if (count < 1) {
      return 0;
    }
    var command = new HashMap<Long, Integer>();
    var nextAndCommand = new HashMap<Pair, Integer>();
    var beforeAndCommand = new HashMap<Pair, Integer>();
    all.forEach(
        (t, n) -> {
          command.merge(t.command, n, Integer::sum);
          nextAndCommand.merge(new Pair(t.next, t.command), n, Integer::sum);
          beforeAndCommand.merge(new Pair(t.before, t.command), n, Integer::sum);
        });
    double sum = 0;
    for (var each : all.entrySet()) {
      Triple t = each.getKey();
      double n = each.getValue();
      sum += n / count * Math.log(
              n * command.get(t.command)
                  / ((double) nextAndCommand.get(new Pair(t.next, t.command)) * beforeAndCommand.get(new Pair(t.before, t.command))));
    }
    return Math.max(0, sum / (world.size() * Math.log(bins)));
  }
}
