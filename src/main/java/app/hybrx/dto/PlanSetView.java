package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One set as the builder shows it.
 *
 * <p>No {@code completed} here: since V12 a template carries no notion of having been done, only of
 * being planned. That belongs to a {@code WorkoutSetLogView}, made when the athlete executes it.
 *
 * @param reps     text, not a number: "8-10", "max", "30s per side" are all real
 * @param weightKg null when bodyweight, or when the athlete has not decided yet
 */
public record PlanSetView(UUID id, short position, String reps, BigDecimal weightKg, Short restSeconds) {

    /**
     * Il carico nella tabella della scheda in lettura: «60» e «62,5», non «60.00» e «62.50».
     *
     * <p>La tabella stampava il numero com'è nella colonna ({@code NUMERIC(6,2)}), e sotto lo stesso
     * esercizio il foglio del trend scriveva «62,5 kg»: due numeri per lo stesso carico sulla stessa
     * pagina. Il testo prende la virgola della lingua come il trend (taglio 4a, 26/09); il campo del
     * foglio, che vuole il punto, passa da {@link #weightForInput()}.
     */
    public String weightForDisplay(java.util.Locale locale) {
        return SetDescription.kg(weightKg, locale);
    }

    /**
     * Il carico nel campo del foglio di modifica: «60» e «62.5», non «60.00» e «62.50».
     *
     * <p>Il campo stampava il numero della colonna, e la stessa serie si leggeva «62,5» sulla pagina e
     * «62.50» nel foglio: il difetto che {@code WorkoutSetLogView.weightForInput} aveva già corretto
     * nel tracker (verifiche del taglio 4a, 26/09). Il punto in ogni lingua: il server legge l'una e
     * l'altra.
     */
    public String weightForInput() {
        return SetDescription.forField(weightKg);
    }

    /** Il recupero nel campo del foglio, in secondi; null senza recupero. */
    public String restForInput() {
        return restSeconds == null ? null : restSeconds.toString();
    }
}
