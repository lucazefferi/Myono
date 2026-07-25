package app.aicoach.common;

import java.util.Arrays;
import java.util.List;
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

    /** Used whenever no valid preference is available. */
    public static final SupportedLanguage DEFAULT = ENGLISH;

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

    public static List<Locale> supportedLocales() {
        return Arrays.stream(values()).map(SupportedLanguage::toLocale).toList();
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
