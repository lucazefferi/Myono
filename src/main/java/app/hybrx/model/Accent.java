package app.hybrx.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The palette, chosen by the athlete: five, each with its own dark ground (the light ones are gone since 29/09: Luca, «solo sfondo scuro»).
 *
 * <p><b>Since 29/09 a palette is the whole look, ground included</b> (Luca: <i>«sostituisci le attuali
 * palette con queste, con i seguenti codici colore; per ora disabilita la scelta dello sfondo chiaro o
 * scuro»</i>). Each is three colours in the 60/30/10 proportion: the ground, the main colour of the
 * interface elements, and the detail. It used to be an accent independent of light or dark, on a ground
 * that belonged to the theme - and the lesson written down then (three times a ground attached to an
 * accent ended up generalised to all of them) is Luca's to overrule, and he did: two of these four are
 * light palettes, so the theme follows the palette, {@link #theme()}, and the light/dark switch is off.
 *
 * <p>A closed enum rather than a free string for the same reason as {@link Theme} and
 * {@link SupportedLanguage}: the value arrives from a form, is written into the {@code data-accent}
 * attribute of the {@code <html>} element, and is stored. Validating against a fixed set means an
 * unexpected value can only fall back to the default - it can never be reflected into the page, which
 * is the whole attack this closes.
 *
 * <p>Each id is also a CSS selector: {@code :root[data-accent="chrome"]} in the stylesheet defines the
 * palette. A fifth is a value here, a block there, a label in the bundles and a CHECK in a migration.
 */
public enum Accent {

    /** Pink and cyan on navy (#031022, #FF009F, #39CDFE): the palette the application was born with, and the default. */
    PINK("pink", Theme.DARK),

    /** Atomic Orange and Ice Cream Blue on deep anthracite (#0D0E15, #FF5C23, #C8F3FF). */
    ATOMIC("atomic", Theme.DARK),

    /** Chrome Violet and Glass Blue on a violet-tinged night (#0B0A14, #5F2CFF, #DFF6FF). */
    CHROME("chrome", Theme.DARK),

    /** Fluorescent green and electric blue on a green-tinged night (#070D0B, #39FF14, #2D7BFF). */
    NEON("neon", Theme.DARK),

    /** Tiffany and coral on a teal-tinged night (#071316, #14C8BF, #FF8A7A). */
    TIFFANY("tiffany", Theme.DARK);

    /** Used whenever no valid preference is available. */
    public static final Accent DEFAULT = PINK;

    private final String id;
    private final Theme theme;

    Accent(String id, Theme theme) {
        this.id = id;
        this.theme = theme;
    }

    /**
     * The ground this palette is drawn on, dark for every one of them. It is the palette's, not the athlete's - the
     * switch is off ("per ora"), and what an athlete stored before is not read.
     */
    public Theme theme() {
        return theme;
    }

    /** The value stored in the database and written into {@code <html data-accent="…">}. */
    public String id() {
        return id;
    }

    /**
     * The message key suffix for this accent's name.
     *
     * <p>Derived from the constant rather than typed twice, so a new accent cannot ship with a
     * missing label — {@code AccentTest} holds that every one of these resolves in both bundles.
     */
    public String messageSuffix() {
        return id;
    }

    /** Parses a value coming from untrusted input; empty when unrecognised. */
    public static Optional<Accent> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(accent -> accent.id.equals(trimmed)).findFirst();
    }

    /** Same as {@link #fromId(String)} but falling back to {@link #DEFAULT}. */
    public static Accent fromIdOrDefault(String id) {
        return fromId(id).orElse(DEFAULT);
    }
}
