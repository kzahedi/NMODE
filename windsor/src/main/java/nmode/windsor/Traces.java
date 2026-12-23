package nmode.windsor;

/** The last {@value #STEPS} steps of a number of values. The simulation writes while the window draws. */
final class Traces {
  static final int STEPS = 1000;

  private float[][] rows = new float[0][];
  private int size;
  private int next;

  synchronized void start(int values) {
    rows = new float[values][STEPS];
    size = 0;
    next = 0;
  }

  /** One step; the parts one after the other are its values. */
  synchronized void add(double[]... parts) {
    int row = 0;
    for (double[] part : parts) {
      for (double value : part) {
        rows[row++][next] = (float) value;
      }
    }
    next = (next + 1) % STEPS;
    size = Math.min(STEPS, size + 1);
  }

  /** Copies one value over time, the oldest first, and returns how many steps there are. */
  synchronized int copy(int value, float[] to) {
    if (value >= rows.length) {
      return 0;
    }
    for (int i = 0; i < size; i++) {
      to[i] = rows[value][(next - size + i + STEPS) % STEPS];
    }
    return size;
  }
}
