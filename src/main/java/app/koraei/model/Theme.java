package app.koraei.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * The two colour themes the interface ships with.
 *
 * <p>A closed enum rather than a free string for the same reason as {@link SupportedLanguage}: the
 * value arrives from a form field, is written into the {@code data-theme} attribute of the
 * {@code <html>} element, and is stored. Validating it against a fixed set means an unexpected
 * value can only fall back to the default — it can never be reflected into the page.
 */
public enum Theme {

    /** The brand look: black with neon pink. */
    DARK("dark"),

    /** For bright surroundings, where a black screen washes out. */
    LIGHT("light");

    /** Used whenever no valid preference is available. */
    public static final Theme DEFAULT = DARK;

    private final String id;

    Theme(String id) {
        this.id = id;
    }

    /** The value stored in the database and written into {@code <html data-theme="…">}. */
    public String id() {
        return id;
    }

    /** Parses a value coming from untrusted input; empty when unrecognised. */
    public static Optional<Theme> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toLowerCase(java.util.Locale.ROOT);
        return Arrays.stream(values()).filter(theme -> theme.id.equals(trimmed)).findFirst();
    }

    /** Same as {@link #fromId(String)} but falling back to {@link #DEFAULT}. */
    public static Theme fromIdOrDefault(String id) {
        return fromId(id).orElse(DEFAULT);
    }
}
