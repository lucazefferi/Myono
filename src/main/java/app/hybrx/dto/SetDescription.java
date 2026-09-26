package app.hybrx.dto;

import java.math.BigDecimal;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Un carico scritto in un modo solo, e "8 × 62,5 kg" - o la metà che c'è.
 *
 * <p><b>Due modi di scrivere un carico, e non uno.</b> Il testo che si legge prende il separatore
 * della lingua - «62,5» in italiano, «62.5» in inglese - come il trend, il coach e SPECIFICA RF-14;
 * il {@code value} di un campo {@code type="number"} vuole il punto in ogni lingua. Tutti e due senza
 * gli zeri che la colonna ({@code NUMERIC(6,2)}) porta con sé: «60», non «60.00». La scheda in
 * lettura stampava il numero della colonna, e sotto lo stesso esercizio il trend scriveva «62,5 kg»
 * (decisioni del 26/09, taglio 4a). {@code EveryLoadIsWrittenOneWayTest} passa gli stessi carichi a
 * ogni metodo che ne stampa uno, e li tiene uguali.
 *
 * <p>La serie intera ("8 × 62,5 kg") sta qui perché la parte che conta è quando un pezzo manca, e
 * ogni vista che lo decideva da sé è il modo in cui una di loro finiva a stampare una "×" appesa.
 */
final class SetDescription {

    private SetDescription() {
    }

    /** "8 × 62,5 kg", "8" o "62,5 kg": la serie come la legge chi la guarda. */
    static String of(String reps, BigDecimal weightKg, Locale locale) {
        String weight = weightKg == null ? null : kg(weightKg, locale) + " kg";
        if (reps != null && weight != null) {
            return reps + " × " + weight;
        }
        return reps != null ? reps : weight;
    }

    /** Il carico da leggere: «62,5» in italiano, «62.5» in inglese, mai «62,50». Null senza carico. */
    static String kg(BigDecimal weightKg, Locale locale) {
        String plain = forField(weightKg);
        return plain == null ? null
                : plain.replace('.', new DecimalFormatSymbols(locale).getDecimalSeparator());
    }

    /**
     * Il carico come lo vuole il {@code value} di un campo numerico: «62.5» in ogni lingua.
     *
     * <p>{@code toPlainString} e non {@code toString}: {@code stripTrailingZeros} su {@code 100.00}
     * dà una scala negativa, e {@code toString} di una scala negativa è «1E+2».
     */
    static String forField(BigDecimal weightKg) {
        return weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString();
    }
}
