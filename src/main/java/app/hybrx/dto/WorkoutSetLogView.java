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

    /** "8 × 10 kg" for the plan column. */
    public String describePlanned() {
        return SetDescription.of(plannedReps, plannedWeightKg);
    }

    /** "8 × 10 kg" for what was actually logged. */
    public String describeActual() {
        return SetDescription.of(reps, weightKg);
    }

    /**
     * The weight as a number input should show it: "30", not "30,00".
     *
     * <p>Reported from a phone. The column is {@code NUMERIC(6,2)}, so the value arrives as 30.00,
     * and a 72px field on a 390px screen shows "30,0(" — a figure clipped mid-digit, which reads as
     * a rendering fault and makes the athlete wonder what the real value is. Two decimal places
     * exist for 17.5 kg dumbbells, not to be printed on round numbers.
     */
    public String weightForInput() {
        return weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString();
    }

    /**
     * Il carico previsto come lo stampa la scatola: "60", non "60,00".
     *
     * <p>Stessa ragione di {@link #weightForInput()} — la colonna è {@code NUMERIC(6,2)} e il numero
     * arriva con due decimali che non dicono niente su un carico tondo. Qui sta sopra al numero
     * scritto, in corpo piccolo, quindi "60,00" sarebbe anche più largo della scatola.
     */
    public String plannedWeightForDisplay() {
        return plannedWeightKg == null ? null : plannedWeightKg.stripTrailingZeros().toPlainString();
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

    /**
     * Una serie che la scheda non ha mai nominato: aggiunta in palestra.
     *
     * <p>Serviva anche a far comparire la colonna dei chili su un esercizio che non ne aveva. Le
     * colonne adesso ci sono sempre — <i>"se creo una scheda senza inserire kg, quando la seguo non
     * posso inserire i carichi"</i> — e quello che resta è la domanda a cui questo metodo risponde
     * davvero: da un piano che non c'è non ci si può discostare.
     */
    public boolean isUnplanned() {
        return plannedReps == null && plannedWeightKg == null && plannedRestSeconds == null;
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
