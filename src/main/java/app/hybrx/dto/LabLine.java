package app.hybrx.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Un valore di un referto: l'esame, il numero, l'unità e il riferimento del laboratorio quando c'è (25/10).
 *
 * <p>Lo stesso record per quello che il modello ha letto e l'atleta deve ancora controllare ({@link LabDraft}) e per
 * quello che è salvato: una forma sola, e il giudizio «basso, alto, nei limiti» si fa in un posto solo
 * ({@link #flag}). Il giudizio lo fa Java confrontando il numero con il riferimento <b>del laboratorio</b>, scritto sul
 * referto: Hybrx non ha soglie sue, e non dice niente su un valore senza riferimento.
 *
 * @param key la chiave che tiene insieme lo stesso esame fra i referti ({@code app.hybrx.model.LabAnalyte})
 * @param name il nome come l'atleta l'ha confermato
 * @param refLow il riferimento più basso, o nullo («&lt; 200» ha solo l'alto)
 */
public record LabLine(String key, String name, BigDecimal value, String unit, BigDecimal refLow, BigDecimal refHigh)
        implements Serializable {

    /** Dove cade il valore rispetto al riferimento del laboratorio. */
    public enum Flag {
        LOW, HIGH, IN_RANGE, NO_RANGE;

        /** Il pezzo della chiave del messaggio: {@code labs.flag.in-range}. */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }

        public boolean out() {
            return this == LOW || this == HIGH;
        }
    }

    /**
     * Un numero come si scrive su un referto italiano o inglese: cifre, al più una virgola o un punto decimale, e il
     * punto delle migliaia quando c'è anche la virgola («1.234,5»). Otto cifre prima e quattro dopo, come
     * {@code NUMERIC(12, 4)}. Niente segno: un valore di laboratorio non è negativo.
     */
    private static final Pattern NUMBER = Pattern.compile("\\d{1,8}(\\.\\d{1,4})?");

    public Flag flag() {
        if (value == null || (refLow == null && refHigh == null)) {
            return Flag.NO_RANGE;
        }
        if (refLow != null && value.compareTo(refLow) < 0) {
            return Flag.LOW;
        }
        if (refHigh != null && value.compareTo(refHigh) > 0) {
            return Flag.HIGH;
        }
        return Flag.IN_RANGE;
    }

    public String valueLabel(Locale locale) {
        return label(value, locale);
    }

    /** «30–400», «&lt; 200», «&gt; 40», o vuoto senza riferimento. */
    public String rangeLabel(Locale locale) {
        if (refLow != null && refHigh != null) {
            return label(refLow, locale) + "–" + label(refHigh, locale);
        }
        if (refHigh != null) {
            return "< " + label(refHigh, locale);
        }
        if (refLow != null) {
            return "> " + label(refLow, locale);
        }
        return "";
    }

    /**
     * Quale riga dice minimo e massimo sotto al nome dell'esame (25/10, Luca: <i>«Le voci devono riportare anche i limiti
     * massimo e minimo»</i>): «Min 30 · Max 400», «Max 200», «Min 40», o nullo senza riferimento. Il messaggio prende il
     * minimo in {0} e il massimo in {1}: {@link #lowLabel} e {@link #highLabel}.
     */
    public String limitsKey() {
        if (refLow != null && refHigh != null) {
            return "labs.limits.both";
        }
        if (refHigh != null) {
            return "labs.limits.max";
        }
        return refLow != null ? "labs.limits.min" : null;
    }

    public String lowLabel(Locale locale) {
        return label(refLow, locale);
    }

    public String highLabel(Locale locale) {
        return label(refHigh, locale);
    }

    /** Il numero con la virgola della lingua e senza zeri in fondo: «14,2», non «14.2000». Vuoto per nullo. */
    public static String label(BigDecimal number, Locale locale) {
        if (number == null) {
            return "";
        }
        String plain = number.stripTrailingZeros().toPlainString();
        char comma = DecimalFormatSymbols.getInstance(locale).getDecimalSeparator();
        return plain.replace('.', comma);
    }

    /**
     * Il numero scritto nel modulo, o nullo quando non è un numero. La virgola e il punto valgono tutti e due come
     * decimali; con tutti e due, il punto è delle migliaia. Si chiede prima {@link TextLimits#fits}, che chiude la
     * strada a un testo lungo.
     */
    public static BigDecimal parse(String typed) {
        if (typed == null || typed.isBlank() || !TextLimits.fits(typed, TextLimits.LAB_NUMBER)) {
            return null;
        }
        String clean = typed.strip().replace(" ", "");
        if (clean.contains(",") && clean.contains(".")) {
            clean = clean.replace(".", "");
        }
        clean = clean.replace(',', '.');
        if (!NUMBER.matcher(clean).matches()) {
            return null;
        }
        try {
            return Decimals.parse(clean);
        } catch (NumberFormatException notReasonable) {
            return null;
        }
    }
}
