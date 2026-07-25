package app.aicoach.importer.fit;

/**
 * Raised when a file cannot be decoded.
 *
 * <p>The message is meant for developers and logs. What the athlete sees is a short, non-technical
 * sentence chosen by the import service — never this text, and never a stack trace (spec RF-06).
 */
public class FitParsingException extends RuntimeException {

    public FitParsingException(String message) {
        super(message);
    }

    public FitParsingException(String message, Throwable cause) {
        super(message, cause);
    }
}
