package app.hybrx.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * How strongly the drawn background is painted behind the page.
 *
 * <p>The artwork is deliberately faint, and faint is a judgement made on one screen. On a bright phone
 * outdoors the same shapes can read as smudges, and somebody who finds any texture behind text tiring
 * should be able to turn it off rather than put up with it. Three steps is the whole setting: as drawn,
 * halved, or gone.
 *
 * <p>A closed enum for the same reason as {@link Theme} and {@link Accent}: the value comes from a form
 * field, is written into the {@code data-background} attribute of the {@code <html>} element, and is
 * stored. Validated against a fixed set, an unexpected value can only fall back to the default — it can
 * never be reflected into the page.
 */
public enum Background {

    /** The artwork as drawn. */
    FULL("full"),

    /** Half strength, for a bright room or a busy screen. */
    SOFT("soft"),

    /** No artwork at all: the flat theme colour, as the application looked before it existed. */
    OFF("off");

    /**
     * Used whenever no valid preference is available.
     *
     * <p>Spento, per ora. L'illustrazione che c'era dietro alle pagine e' uscita in attesa di quella
     * nuova - <i>"togli selettore sfondi impostandolo in automatico su spento per ora, poi generero'
     * un'immagine da mettere in sfondo successivamente"</i> - e con lei sono usciti i tre bottoni dal
     * selettore dei colori. Il resto resta in piedi: la colonna, il CHECK e i tre passi, che e'
     * esattamente quello che serve quando l'immagine arriva.
     */
    public static final Background DEFAULT = OFF;

    private final String id;

    Background(String id) {
        this.id = id;
    }

    /** The value stored in the database and written into {@code <html data-background="…">}. */
    public String id() {
        return id;
    }

    /** The message-key suffix for this step's label, which is the same string by design. */
    public String messageSuffix() {
        return id;
    }

    /** Parses a value coming from untrusted input; empty when unrecognised. */
    public static Optional<Background> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toLowerCase(java.util.Locale.ROOT);
        return Arrays.stream(values()).filter(step -> step.id.equals(trimmed)).findFirst();
    }

    /** Same as {@link #fromId(String)} but falling back to {@link #DEFAULT}. */
    public static Background fromIdOrDefault(String id) {
        return fromId(id).orElse(DEFAULT);
    }
}
