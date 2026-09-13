package app.hybrx.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The accent colour, chosen by the athlete and independent of light or dark.
 *
 * <p>Two separate settings on purpose. {@link Theme} decides the surfaces — whether the page is black
 * or white, which is a decision about the light you are standing in. This decides the one colour that
 * marks everything that matters, which is a decision about taste. Folding them into a single
 * "eight themes" enum would mean an athlete who steps outdoors and switches to light has also
 * silently agreed to change their colour.
 *
 * <p>A closed enum rather than a free string for the same reason as {@link Theme} and
 * {@link SupportedLanguage}: the value arrives from a form, is written into the {@code data-accent}
 * attribute of the {@code <html>} element, and is stored. Validating against a fixed set means an
 * unexpected value can only fall back to the default — it can never be reflected into the page, which
 * is the whole attack this closes.
 *
 * <p>Each id is also a CSS selector: {@code :root[data-accent="tiffany"]} in the stylesheet defines
 * the seven accent tokens twice, once for dark surfaces and once for light. Adding a fifth colour is
 * a value here plus two blocks there, and nothing else.
 */
public enum Accent {

    /** The brand colour, and the default: neon pink. */
    PINK("pink"),

    /** Neon green. */
    GREEN("green"),

    /** Neon orange. */
    ORANGE("orange"),

    /** Tiffany — the one accent named after a colour that already exists, #0ABAB5. */
    TIFFANY("tiffany"),

    /**
     * Volt on asphalt: the palette of technical running kit and the OCR world.
     *
     * <p>Asked for by name — "Tactical Performance" — and it is the first accent that also moves the
     * surfaces: anthracite rather than near-black, because volt yellow on true black is a torch in a
     * dark room and on asphalt it is a marking on a road. Extreme contrast, far less tiring than the
     * magenta, and it reads fast rather than pretty.
     */
    VOLT("volt"),

    /**
     * Mint and ice on slate: the register of a recovery instrument rather than a race kit.
     *
     * <p>"Clinical Bio-Tech" — the palette Whoop and Oura settled on, and for the same reason: it
     * says measurement and recovery instead of effort, and it is the easiest of the six on the eye
     * at six in the morning. Its surfaces carry a blue cast, which is what separates it from the
     * Tiffany accent standing on the same near-black as everything else.
     */
    ICE("ice"),

    /**
     * Bianco e nero: l'unico accento che non e' un colore.
     *
     * <p>Chiesto per nome - "una palette bianco/nero" - e sara' anche il fondo su cui appoggiare
     * l'immagine che arrivera' dietro alle pagine: un'illustrazione dietro sei accenti fluorescenti
     * e' sei immagini da disegnare, dietro il bianco e nero e' una.
     *
     * <p>E' anche l'unico che si inverte con il tema, e l'unico che puo' farlo. Gli altri sei sono
     * una decisione sul gusto, indipendente dalla luce in cui si sta, e restano lo stesso colore su
     * fondo nero e su fondo bianco. Questo invece <em>e'</em> l'estremo neutro, e l'estremo neutro e'
     * definito rispetto al fondo: bianco su nero diventa nero su bianco, altrimenti in tema chiaro
     * sarebbe un riempimento bianco su una carta bianca - cioe' un bottone invisibile.
     */
    MONO("mono"),

    /**
     * L'arancione su un fondo blu navy scuro.
     *
     * <p>Chiesto per provarlo: <i>"voglio testare uno sfondo blu navy scuro con l'arancione"</i>.
     *
     * <p><b>E' l'unico accento che porta anche il fondo</b>, e per questo si chiama con il colore
     * della pagina e non con quello dell'accento: scegliendolo non cambia solo la tinta dei numeri,
     * cambia la stanza. Volt e ice avevano avuto due fondi loro e li hanno persi; questo nasce con
     * il fondo come sua ragione di esistere.
     *
     * <p>L'arancione non e' nuovo - e' lo stesso di {@link #ORANGE} - ed e' il complementare del
     * blu, che e' il motivo per cui la coppia regge. Su tema chiaro il fondo resta quello di tutti:
     * un navy schiarito e' un grigio-azzurro, e una pagina chiara con l'arancione funziona gia'.
     */
    NAVY("navy");

    /** Used whenever no valid preference is available. */
    public static final Accent DEFAULT = PINK;

    private final String id;

    Accent(String id) {
        this.id = id;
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
