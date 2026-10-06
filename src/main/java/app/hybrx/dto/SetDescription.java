package app.hybrx.dto;

import java.math.BigDecimal;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Un carico scritto in un modo solo, e "8 × 62,5 kg" - o la metà che c'è.
 *
 * <p><b>Un modo solo, anche nei campi.</b> Il testo che si legge prende il separatore della lingua -
 * «62,5» in italiano, «62.5» in inglese - come il trend, il coach e SPECIFICA RF-14; e lo stesso il
 * {@code value} delle scatole, quella del tracker ({@code WorkoutSetLogView.weightForInput}) e dal 05/10
 * quella della scheda ({@code PlanSetView.weightForInput}), dove il foglio di prima scriveva il punto in
 * ogni lingua. Il server legge la virgola e il punto ({@code SetFields.WEIGHT_PATTERN}): dal 26/09
 * nessun campo del carico è numerico. Senza gli zeri che la colonna ({@code NUMERIC(6,2)}) porta con
 * sé: «60», non «60.00». La scheda in
 * lettura stampava il numero della colonna, e sotto lo stesso esercizio il trend scriveva «62,5 kg»
 * (decisioni del 26/09, taglio 4a). {@code EveryLoadIsWrittenOneWayTest} passa gli stessi carichi a
 * ogni metodo che ne stampa uno, e li tiene uguali.
 *
 * <p>La serie intera ("8 × 62,5 kg") sta qui perché la parte che conta è quando un pezzo manca, e
 * ogni vista che lo decideva da sé è il modo in cui una di loro finiva a stampare una "×" appesa.
 */
public final class SetDescription {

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

    /**
     * Il carico da leggere, e da scrivere nelle scatole della scheda e del tracker: «62,5» in italiano, «62.5» in
     * inglese, mai «62,50». Null senza carico.
     *
     * <p>{@code toPlainString} e non {@code toString}: {@code stripTrailingZeros} su {@code 100.00} dà una scala
     * negativa, e {@code toString} di una scala negativa è «1E+2».
     */
    public static String kg(BigDecimal weightKg, Locale locale) {
        return weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString()
                .replace('.', new DecimalFormatSymbols(locale).getDecimalSeparator());
    }
}
