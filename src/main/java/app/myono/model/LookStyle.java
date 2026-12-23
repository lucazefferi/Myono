package app.myono.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * How the interface is drawn, chosen by the athlete beside the palette: «Bento», the tiles and full colours, or «Vetro», one dark
 * glass for every card. Vetro took the place of «Galassia» on 22/12 and keeps its id, {@code galassia}: the stored rows did not move.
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

    /** Since 15/12 the Galassia of the mocks, without the halos; the default from 16/12 (V294) to 23/12. */
    BENTO("bento"),

    /** «Vetro» since 22/12, and the default since 23/12 (V299); as «Galassia» it was from 28/11 (V260) to 16/12. */
    GALASSIA("galassia");

    /**
     * Used whenever no valid preference is available, and the look every account starts with: the same value as the column's
     * default. Vetro since 23/12 for everybody, the accounts in Bento included (V299, Luca: «imposta vetro come tema predefinito»).
     * Whoever goes back to Bento stays there: the choice is on the account, and nothing writes that row again.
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
