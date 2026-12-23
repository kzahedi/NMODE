package nmode.brightwell;

import nmode.cholsey.LearningRule;
import nmode.cholsey.Network;

/** In which state the network is when the varied parameter takes its next value. */
public enum Sweep {
  /** Always the start of the {@link Setup}. */
  RESTART,
  /** Another random start for each value, the same ones every time. Shows behaviours that exist side by side. */
  RANDOM,
  /**
   * The state in which the previous, smaller value left it. Together with {@link #DOWNWARDS} this shows hysteresis:
   * where both differ, the behaviour depends on the past. Cannot use several cores.
   */
  UPWARDS,
  /** The state in which the previous, larger value left it. */
  DOWNWARDS;

  interface Column {
    void calculate(int index, Network network);
  }

  /** Calls {@code column} for every value of the axis, with a network that is ready to run with that value. */
  void run(Setup setup, Axis axis, Monitor monitor, Column column) {
    Parameter parameter = axis.parameter();
    parameter.check(setup.genome());
    LearningRule rule = setup.rule();
    if (this == RESTART || this == RANDOM) {
      Tasks.parallel(
          axis.count(),
          monitor,
          i -> {
            Network network = (this == RANDOM ? setup.withRandomStart(i) : setup).network(rule);
            parameter.apply(network, axis.value(i));
            column.calculate(i, network);
          });
    } else {
      Network network = setup.network(rule);
      Tasks.inOrder(
          axis.count(),
          monitor,
          i -> {
            int index = this == UPWARDS ? i : axis.count() - 1 - i;
            parameter.apply(network, axis.value(index));
            column.calculate(index, network);
          });
    }
  }
}
