package app.myono.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * How the interface is drawn, chosen by the athlete beside the palette: «Bento», the tiles and full colours the application
 * had until 12/11, or «Galassia», the same tiles with thin lights and halos in the palette's two colours.
 *
 * <p>Luca, 12/11, on the mocks of the ring and of «Myono dice»: <i>«imposta un selettore affianco a quello delle palette che
 * permette di passare dallo stile attuale (bento, un pallino color accento pieno) e uno per passare a questo (stile galassia,
 * pallino con alone glow)»</i>. Two axes, not one: every palette exists in both styles.
 *
 * <p>A closed enum for the same reason as {@link Accent}: the value arrives from a form, is stored, and is written into
 * {@code <html data-style="…">}, where the stylesheet keys off it ({@code :root[data-style="galassia"]}). An unknown value
 * can only fall back to the default, never reach the page. A third style is a value here, a block in the sheet, a label in
 * the bundles and a CHECK in a migration (V226).
 */
public enum LookStyle {

    /** Tiles of brushed metal, the accent full: the look of every athlete until 12/11, chosen from the profile since 28/11. */
    BENTO("bento"),

    /** The same tiles, with the ring, the coach's box, the week's pills and the greeting's wave lit by a halo; the default. */
    GALASSIA("galassia");

    /**
     * Used whenever no valid preference is available, and the look every account starts with (V259). Galassia since 28/11,
     * for everybody, existing accounts included (Davide: «Imposta per tutti tassativamente stile tema di default galassia. E
     * poi il Bento semmai se lo mettono loro»); Bento until then, when «nobody changes look without asking for it».
     */
    public static final LookStyle DEFAULT = GALASSIA;

    private final String id;

    LookStyle(String id) {
        this.id = id;
    }

    /** The value stored in the database and written into {@code <html data-style="…">}; also the message key suffix. */
    public String id() {
        return id;
    }

    /** Parses a value coming from untrusted input; empty when unrecognised. */
    public static Optional<LookStyle> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(style -> style.id.equals(trimmed)).findFirst();
    }

    /** Same as {@link #fromId(String)} but falling back to {@link #DEFAULT}. */
    public static LookStyle fromIdOrDefault(String id) {
        return fromId(id).orElse(DEFAULT);
    }
}
