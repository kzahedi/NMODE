package nmode.donnington;

/**
 * YARS did not start, crashed or did not answer in time. The process has been stopped. The simulator can still be used:
 * the next reset starts a new one, so the trial can be repeated.
 */
public final class YarsException extends RuntimeException {
  private static final long serialVersionUID = 1;

  YarsException(String message, Throwable cause) {
    super(message, cause);
  }
}
