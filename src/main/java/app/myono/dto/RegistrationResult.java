package app.myono.dto;

/**
 * Outcome of a registration attempt: either it worked, or it did not and this is the message to
 * show.
 *
 * <p>Note that an email already registered is reported as a success, with nothing created. The real
 * reason is written to the security log for operators; the visitor must not be able to tell whether
 * an address has an account on a health platform (spec §7.2, scan S-026).
 *
 * @param success    whether the visitor is told the account was created
 * @param messageKey i18n key of the message to display, {@code null} when successful
 * @param opened     whether a new account was created and is already active: only then the visitor is signed in (31/12). An
 *                   address already here never is, so whoever writes somebody else's learns that it has an account; accepted, and
 *                   written in docs/DECISIONI.md 2026-12-31 (3)
 */
public record RegistrationResult(boolean success, String messageKey, boolean opened) {

    public static RegistrationResult ok() {
        return new RegistrationResult(true, null, false);
    }

    /** A new account, already active. */
    public static RegistrationResult entered() {
        return new RegistrationResult(true, null, true);
    }

    public static RegistrationResult failed(String messageKey) {
        return new RegistrationResult(false, messageKey, false);
    }
}
