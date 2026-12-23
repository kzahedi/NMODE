package nmode.windsor;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronType;

/**
 * Where the neurons of a network stand: inputs left, outputs and read buffers right, hidden ones between. More hidden
 * neurons stand in more columns and get smaller.
 */
record NetworkLayout(double[] x, double[] y, double[] radius, boolean roomForNames) {
  private static final double NAME = 18;

  static NetworkLayout of(Genome genome, double w, double h, double left, double right, double pad, double largest) {
    int size = genome.neurons().size();
    int inputs = genome.count(NeuronType.INPUT);
    int hidden = genome.count(NeuronType.HIDDEN);
    int ends = size - inputs - hidden;
    int outputs = genome.count(NeuronType.OUTPUT);
    double height = Math.max(1, h - 2 * pad);
    double width = Math.max(1, w - left - right);

    int columns = hidden <= 10 ? 2 : Math.min(9, hidden / 6 + 2);
    double from = columns == 2 ? 0.40 : 0.2;
    double apart = columns == 2 ? 0.24 : 0.6 / (columns - 1);
    double nearest =
        hidden < 2
            ? height
            : Math.min(Math.hypot(apart * width, height / hidden), columns * height / hidden);
    double hiddenRadius = Math.clamp(0.42 * nearest, 2, largest);

    double[] x = new double[size];
    double[] y = new double[size];
    double[] radius = new double[size];
    int input = 0;
    int output = 0;
    int buffer = 0;
    int between = 0;
    for (int i = 0; i < size; i++) {
      switch (genome.neurons().get(i).type()) {
        case INPUT -> {
          x[i] = left;
          y[i] = pad + height * (input++ + 0.5) / inputs;
          radius[i] = Math.clamp(0.42 * height / inputs, 2, largest);
        }
        case OUTPUT, READ_BUFFER -> {
          int number = genome.neurons().get(i).type() == NeuronType.OUTPUT ? output++ : outputs + buffer++;
          x[i] = w - right;
          y[i] = pad + height * (number + 0.5) / ends;
          radius[i] = Math.clamp(0.42 * height / ends, 2, largest);
        }
        case HIDDEN -> {
          x[i] = left + width * (from + apart * (between % columns));
          y[i] = pad + height * (between++ + 0.5) / hidden;
          radius[i] = hiddenRadius;
        }
      }
    }
    // Two columns, so the next name below is two neurons further.
    boolean room = columns == 2 && 2 * height / Math.max(2, hidden) >= 2 * hiddenRadius + NAME;
    return new NetworkLayout(x, y, radius, room);
  }
}
