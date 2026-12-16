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

    /** Since 15/12 the Galassia of the mocks, without the halos; the default since 16/12 (V294). */
    BENTO("bento"),

    /** The same tiles, with the ring and the coach's box lit by a halo; the default from 28/11 to 16/12, chosen from the profile. */
    GALASSIA("galassia");

    /**
     * Used whenever no valid preference is available, and the look every account starts with (V294). Bento since 16/12, for
     * everybody, the accounts in Galassia included (Luca: «imposta bento come stile predefinito per tutti, chi era galassia
     * viene portato automaticamente a bento»); Galassia from 28/11 (V260), Bento before.
     */
    public static final LookStyle DEFAULT = BENTO;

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
