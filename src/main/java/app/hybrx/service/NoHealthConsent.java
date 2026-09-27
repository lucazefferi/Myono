package app.hybrx.service;

/**
 * An upload from the phone arrived without a consent to read it: withdrawn since the page was drawn, or
 * given to a text that is no longer today's (taglio 9, D6, 27/09).
 *
 * <p>Thrown by the three services that save a reading, before they write anything, and answered by
 * {@code HealthSyncController} with a 409 carrying {@code CONSENT} - which the script reads as «ask
 * again», not as «your session went». Its own type rather than an {@code IllegalArgumentException},
 * which the controller answers as a malformed request: the request is well formed, the permission is
 * what is missing.
 */
public class NoHealthConsent extends RuntimeException {

    public NoHealthConsent() {
        super("No consent to this health reading");
    }
}
