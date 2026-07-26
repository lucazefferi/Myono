package app.koraei.exception;

/**
 * Thrown when a resource does not exist <em>or</em> does not belong to the current user.
 *
 * <p>Both cases collapse into this single exception on purpose (spec §7.6): answering "404 not
 * found" for someone else's resource avoids confirming that it exists at all.
 */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
