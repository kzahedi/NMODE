package nmode.reading;

/**
 * A file is damaged or not what it should be. The message says what is wrong and where.
 *
 * <p>Unchecked, because {@link OldXml#individuals} finds mistakes while its stream is being used.
 */
public final class FileFormatException extends RuntimeException {
  private static final long serialVersionUID = 1;

  FileFormatException(String message) {
    super(message);
  }

  FileFormatException(String message, Throwable cause) {
    super(message, cause);
  }
}
