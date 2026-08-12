package app.koraei.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * UI languages the application ships with.
 *
 * <p>Kept as a closed enum rather than accepting any {@link Locale}: the language tag arrives from
 * user input (a query parameter, a cookie, a form field), and validating it against a fixed set
 * means an unexpected value can only fall back to the default, never end up stored or reflected
 * back into a response.
 */
public enum SupportedLanguage {
    ENGLISH("en"),
    ITALIAN("it");

    /**
     * Used whenever no valid preference is available.
     *
     * <p>Italian. The application is built and used in Italian, and the browser's {@code
     * Accept-Language} is deliberately not consulted: a phone set to English belonging to somebody who
     * trains in Italian would open the sign-in page in the wrong language, and the first screen is
     * exactly where a new athlete has no idea there is a switch. The switch is in the top bar, beside
     * the colours, and what it chooses is remembered on the account.
     *
     * <p>Every decision reads this one constant: the locale resolver's fallback, the language column's
     * initial value on a new account, and the coach's instruction about which language to answer in.
     */
    public static final SupportedLanguage DEFAULT = ITALIAN;

    private final String tag;

    SupportedLanguage(String tag) {
        this.tag = tag;
    }

    /** The IETF language tag as stored in the database and used in URLs. */
    public String tag() {
        return tag;
    }

    public Locale toLocale() {
        return Locale.forLanguageTag(tag);
    }

    /**
     * Parses a language tag coming from untrusted input.
     *
     * @param tag a tag such as {@code "it"} or {@code "en-GB"}; may be null
     * @return the matching language, or empty when unsupported
     */
    public static Optional<SupportedLanguage> fromTag(String tag) {
        if (tag == null || tag.isBlank()) {
            return Optional.empty();
        }
        // Match on the primary subtag so "en-GB" and "it-IT" resolve too.
        String primary = Locale.forLanguageTag(tag).getLanguage();
        return Arrays.stream(values()).filter(language -> language.tag.equals(primary)).findFirst();
    }

    /** Same as {@link #fromTag(String)} but falling back to {@link #DEFAULT}. */
    public static SupportedLanguage fromTagOrDefault(String tag) {
        return fromTag(tag).orElse(DEFAULT);
    }
}
