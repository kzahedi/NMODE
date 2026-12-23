package nmode.donnington;

/** The little linear algebra that the tests need. */
final class Matrices {
  private Matrices() {}

  static double[][] times(double[][] a, double[][] b) {
    var product = new double[a.length][b[0].length];
    for (int i = 0; i < a.length; i++) {
      for (int j = 0; j < b[0].length; j++) {
        for (int k = 0; k < b.length; k++) {
          product[i][j] += a[i][k] * b[k][j];
        }
      }
    }
    return product;
  }

  static double[][] transposed(double[][] a) {
    var result = new double[a[0].length][a.length];
    for (int i = 0; i < a.length; i++) {
      for (int j = 0; j < a[0].length; j++) {
        result[j][i] = a[i][j];
      }
    }
    return result;
  }

  /** The solution of a * x = b, by elimination with the largest pivot. */
  static double[] solve(double[][] a, double[] b) {
    int n = b.length;
    var m = new double[n][];
    for (int i = 0; i < n; i++) {
      m[i] = a[i].clone();
    }
    double[] x = b.clone();
    for (int i = 0; i < n; i++) {
      int pivot = i;
      for (int r = i + 1; r < n; r++) {
        if (Math.abs(m[r][i]) > Math.abs(m[pivot][i])) {
          pivot = r;
        }
      }
      double[] row = m[pivot];
      m[pivot] = m[i];
      m[i] = row;
      double value = x[pivot];
      x[pivot] = x[i];
      x[i] = value;
      for (int r = i + 1; r < n; r++) {
        double factor = m[r][i] / m[i][i];
        for (int c = i; c < n; c++) {
          m[r][c] -= factor * m[i][c];
        }
        x[r] -= factor * x[i];
      }
    }
    for (int i = n - 1; i >= 0; i--) {
      for (int c = i + 1; c < n; c++) {
        x[i] -= m[i][c] * x[c];
      }
      x[i] /= m[i][i];
    }
    return x;
  }
}
