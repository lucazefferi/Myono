package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * L'altezza e le circonferenze del profilo come si scrivono in un campo: la forma è una, per la pagina e
 * per il server, come il peso ({@link BodyWeightField}).
 *
 * <p><b>Il difetto da cui nasce (27/09, taglio 9, D2).</b> Peso, altezza e le tre circonferenze del profilo
 * erano {@code type="number"}, e Chromium in italiano perde la virgola scritta con la tastiera: «62,5» nel
 * peso diventava 625 e tornava con «Inserisci un peso tra 25 e 400 kg» - il motivo sbagliato; «168,5»
 * nell'altezza 1685; «80,5» nell'addome 805. E «39,5» nel peso diventava 395, valido, salvato due volte:
 * nel profilo e come pesata di oggi. Ora sono campi di testo con {@code inputmode="decimal"} e queste forme
 * come {@code pattern}, e il server guarda la forma prima del numero: il convertitore dei decimali legge
 * anche «٦٢», «6.25e1» e «+62», che il campo ferma. La scala resta dove stava, nelle annotazioni di
 * {@code ProfileForm}.
 */
public final class BodyMeasureField {

    /**
     * L'altezza: due o tre cifre, poi la virgola o il punto e al più due decimali (la colonna è
     * {@code NUMERIC(5,2)}). Senza ancore, come {@link BodyWeightField#PATTERN}: il browser legge il
     * {@code pattern} come il valore intero, e il server anche.
     */
    public static final String HEIGHT = "[0-9]{2,3}([.,][0-9]{1,2})?";

    /** Una circonferenza: due o tre cifre e al più un decimale (le colonne sono a un decimale). */
    public static final String CIRCUMFERENCE = "[0-9]{2,3}([.,][0-9])?";

    private static final Pattern HEIGHT_SHAPE = Pattern.compile(HEIGHT);
    private static final Pattern CIRCUMFERENCE_SHAPE = Pattern.compile(CIRCUMFERENCE);

    private BodyMeasureField() {
    }

    /** L'altezza scritta, o null quando non ha la forma di un'altezza (o è vuota). */
    public static BigDecimal height(String typed) {
        return parse(typed, HEIGHT_SHAPE);
    }

    /** Una circonferenza scritta, o null quando non ne ha la forma (o è vuota). */
    public static BigDecimal circumference(String typed) {
        return parse(typed, CIRCUMFERENCE_SHAPE);
    }

    /** Qualcosa è stato scritto, e non è un'altezza che questo server legge. Il vuoto non lo è. */
    public static boolean unreadableHeight(String typed) {
        return written(typed) && height(typed) == null;
    }

    /** Qualcosa è stato scritto, e non è una circonferenza che questo server legge. */
    public static boolean unreadableCircumference(String typed) {
        return written(typed) && circumference(typed) == null;
    }

    /** Il numero come lo si legge, per il {@code value} del campo: «168,5» e non «168.50». */
    public static String forInput(BigDecimal value, Locale locale) {
        return value == null ? null : SetDescription.kg(value, locale == null ? Locale.ITALIAN : locale);
    }

    /** Quello che è stato scritto, per il flash di un rifiuto, al più un carattere oltre il campo. */
    public static String forTheFlash(String typed) {
        if (typed == null) {
            return null;
        }
        return typed.length() > TextLimits.BODY_MEASURE + 1
                ? typed.substring(0, TextLimits.BODY_MEASURE + 1) : typed;
    }

    private static boolean written(String typed) {
        return typed != null && !typed.isBlank();
    }

    private static BigDecimal parse(String typed, Pattern shape) {
        if (!written(typed)) {
            return null;
        }
        String text = typed.strip();
        if (text.length() > TextLimits.BODY_MEASURE || !shape.matcher(text).matches()) {
            return null;
        }
        try {
            return Decimals.parse(text);
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
