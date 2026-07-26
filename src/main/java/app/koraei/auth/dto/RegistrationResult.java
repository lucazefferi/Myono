package app.koraei.auth.dto;

/**
 * Outcome of a registration attempt: either it worked, or it did not and this is the message to
 * show.
 *
 * <p>Note that a rejection because the email is already registered uses the same generic text as
 * other failures. The real reason is written to the security log for operators; the visitor must
 * not be able to tell whether an address has an account on a health platform (spec §7.2).
 *
 * @param success    whether the account was created
 * @param messageKey i18n key of the message to display, {@code null} when successful
 */
public record RegistrationResult(boolean success, String messageKey) {

    public static RegistrationResult ok() {
        return new RegistrationResult(true, null);
    }

    public static RegistrationResult failed(String messageKey) {
        return new RegistrationResult(false, messageKey);
    }
}
