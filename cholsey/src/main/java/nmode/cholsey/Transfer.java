package nmode.cholsey;

/** The transfer function of output and hidden neurons. */
public enum Transfer {
  TANH {
    @Override
    public double apply(double x) {
      // From here on the result is exactly 1 or -1. Without this, exp overflows and the result is NaN above 709.
      if (x > 20) {
        return 1;
      }
      if (x < -20) {
        return -1;
      }
      // Not Math.tanh: this formula gives the same digits as the original ISEE.
      double a = Math.exp(x);
      double b = Math.exp(-x);
      return (a - b) / (a + b);
    }

    @Override
    public double derivative(double x) {
      double y = apply(x);
      return 1 - y * y;
    }
  },
  SIGMOID {
    @Override
    public double apply(double x) {
      return 1 / (1 + Math.exp(-x));
    }

    @Override
    public double derivative(double x) {
      double y = apply(x);
      return y * (1 - y);
    }
  };

  public abstract double apply(double x);

  public abstract double derivative(double x);
}
