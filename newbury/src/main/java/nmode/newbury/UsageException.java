package nmode.newbury;

/** The command was called in a wrong way. The message is for the person who typed it. */
final class UsageException extends RuntimeException {
  private static final long serialVersionUID = 1;

  UsageException(String message) {
    super(message);
  }
}
