package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * One logged set: what the template said, and what actually happened.
 *
 * @param plannedReps the reps snapshotted from the template when the workout started
 * @param reps        what the athlete actually did, editable in real time on the tracker
 */
public record WorkoutSetLogView(UUID id, short position,
        String plannedReps, BigDecimal plannedWeightKg, Short plannedRestSeconds,
        String reps, BigDecimal weightKg, Short restSeconds, boolean completed) {

    /** "8 × 62,5 kg" for what was actually logged, with the language's decimal separator. */
    public String describeActual(java.util.Locale locale) {
        return SetDescription.of(reps, weightKg, locale);
    }

    /**
     * The weight as a number input should show it: "30", not "30,00" — and with a point in every
     * language, which is what the {@code value} of a {@code type="number"} field takes.
     *
     * <p>Reported from a phone. The column is {@code NUMERIC(6,2)}, so the value arrives as 30.00,
     * and a 72px field on a 390px screen shows "30,0(" — a figure clipped mid-digit, which reads as
     * a rendering fault and makes the athlete wonder what the real value is. Two decimal places
     * exist for 17.5 kg dumbbells, not to be printed on round numbers.
     */
    public String weightForInput() {
        return SetDescription.forField(weightKg);
    }

    /**
     * Il carico fatto come si legge, nella tabella di una seduta finita: «62,5», come il trend.
     * Era {@link #weightForInput()}, cioè il valore del campo col punto, stampato come testo.
     */
    public String weightForDisplay(java.util.Locale locale) {
        return SetDescription.kg(weightKg, locale);
    }

    /**
     * Il carico previsto come lo stampa la scatola: "60" e "62,5", non "60,00" né "62.5".
     *
     * <p>La colonna è {@code NUMERIC(6,2)} e il numero arriva con due decimali che non dicono niente
     * su un carico tondo. Qui sta sopra al numero scritto, in corpo piccolo, quindi "60,00" sarebbe
     * anche più largo della scatola; ed è testo, quindi prende la virgola della lingua, come il
     * valore dentro alla scatola che il browser mostra in italiano (taglio 4a, 26/09).
     */
    public String plannedWeightForDisplay(java.util.Locale locale) {
        return SetDescription.kg(plannedWeightKg, locale);
    }

    /**
     * Le tre differenze, una per colonna.
     *
     * <p>{@link #isDeviated()} dice che QUALCOSA in questa serie è andato diversamente, e serve al
     * coach; queste dicono QUALE, e servono alla scatola: il numero del piano si accende solo sopra
     * il valore che è cambiato davvero. Con la sola isDeviated una ripetizione in meno accendeva
     * anche il carico e il recupero, che erano quelli previsti.
     *
     * <p>Falso dove il piano non dice niente: un esercizio aggiunto in palestra non ha un piano da
     * cui discostarsi, e sopra alle sue scatole non c'è nessun numero da accendere.
     */
    public boolean repsDiffer() {
        return plannedReps != null && !Objects.equals(reps, plannedReps);
    }

    /** Il carico, confrontato con {@code compareTo}: 60 e 60.00 sono lo stesso carico. */
    public boolean weightDiffers() {
        return plannedWeightKg != null && !equalWeight(weightKg, plannedWeightKg);
    }

    public boolean restDiffers() {
        return plannedRestSeconds != null && !Objects.equals(restSeconds, plannedRestSeconds);
    }

    /** Whether this set was actually done differently from what the template said. */
    public boolean isDeviated() {
        return !Objects.equals(reps, plannedReps)
                || !equalWeight(weightKg, plannedWeightKg)
                || !Objects.equals(restSeconds, plannedRestSeconds);
    }

    private static boolean equalWeight(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }
}
