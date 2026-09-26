package app.hybrx.dto;

import java.math.BigDecimal;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Un carico scritto in un modo solo, e "8 × 62,5 kg" - o la metà che c'è.
 *
 * <p><b>Due modi di scrivere un carico, e non uno.</b> Il testo che si legge prende il separatore
 * della lingua - «62,5» in italiano, «62.5» in inglese - come il trend, il coach e SPECIFICA RF-14;
 * il {@code value} del campo del foglio della scheda ha il punto in ogni lingua. Non perché il campo
 * lo voglia: dal 26/09 nessun campo del carico è numerico, e il server legge la virgola e il punto
 * ({@code SetFields.WEIGHT_PATTERN}); è una scelta rimasta al foglio, in DA-FARE §23, mentre la
 * scatola del tracker scrive come si legge ({@code WorkoutSetLogView.weightForInput}). Tutti e due senza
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
     * Il carico col punto in ogni lingua, «62.5»: il {@code value} del campo del foglio della scheda,
     * e la base di {@link #kg}. Il campo non è numerico e prenderebbe anche la virgola: il punto lì è
     * una scelta aperta (DA-FARE §23), non una richiesta del campo.
     *
     * <p>{@code toPlainString} e non {@code toString}: {@code stripTrailingZeros} su {@code 100.00}
     * dà una scala negativa, e {@code toString} di una scala negativa è «1E+2».
     */
    static String forField(BigDecimal weightKg) {
        return weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString();
    }
}
