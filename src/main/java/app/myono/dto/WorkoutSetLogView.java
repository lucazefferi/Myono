package app.myono.dto;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * One logged set: what the template said, and what actually happened.
 *
 * @param plannedReps the reps snapshotted from the template when the workout started
 * @param reps        what the athlete actually did, editable in real time on the tracker
 * @param added       la serie è stata aggiunta in seduta, non viene dalla scheda
 * @param plannedRestUpToSeconds il recupero più lungo, quando la scheda l'ha scritto come intervallo («90/120»); null
 *                    per un recupero solo
 * @param leftDone    il primo lato fatto, su un esercizio a braccio o gamba singola (V280)
 * @param rightDone   l'altro lato fatto
 */
public record WorkoutSetLogView(UUID id,
        String plannedReps, BigDecimal plannedWeightKg, Short plannedRestSeconds,
        String reps, BigDecimal weightKg, Short restSeconds, boolean completed, boolean added,
        Short plannedRestUpToSeconds, boolean leftDone, boolean rightDone) {

    /** A set ticked on both sides at once: views built before V280, in the tests. */
    public WorkoutSetLogView(UUID id, String plannedReps, BigDecimal plannedWeightKg, Short plannedRestSeconds,
            String reps, BigDecimal weightKg, Short restSeconds, boolean completed, boolean added,
            Short plannedRestUpToSeconds) {
        this(id, plannedReps, plannedWeightKg, plannedRestSeconds, reps, weightKg, restSeconds, completed, added,
                plannedRestUpToSeconds, completed, completed);
    }

    /** Una serie con un recupero solo: le viste costruite prima del 01/11, nelle prove. */
    public WorkoutSetLogView(UUID id, String plannedReps, BigDecimal plannedWeightKg, Short plannedRestSeconds,
            String reps, BigDecimal weightKg, Short restSeconds, boolean completed, boolean added) {
        this(id, plannedReps, plannedWeightKg, plannedRestSeconds, reps, weightKg, restSeconds, completed, added, null);
    }

    /**
     * Il recupero previsto come si legge sopra la scatola: «90», o «90-120» quando la scheda dice un intervallo (01/11). Il
     * timer parte dal primo, che è anche quello della scatola.
     */
    public String plannedRestLabel() {
        if (plannedRestSeconds == null) {
            return null;
        }
        return plannedRestUpToSeconds == null ? plannedRestSeconds.toString()
                : plannedRestSeconds + "-" + plannedRestUpToSeconds;
    }

    /** Una serie della scheda, non aggiunta in seduta: le viste costruite prima, nelle prove. */
    public WorkoutSetLogView(UUID id, String plannedReps, BigDecimal plannedWeightKg, Short plannedRestSeconds,
            String reps, BigDecimal weightKg, Short restSeconds, boolean completed) {
        this(id, plannedReps, plannedWeightKg, plannedRestSeconds, reps, weightKg, restSeconds, completed, false);
    }

    /**
     * Se la serie si può togliere: l'ha aggiunta l'atleta in seduta (o nel foglio «Sostituisci per oggi») e non è ancora
     * spuntata (Luca, 08/10: <i>«ho aggiunto una serie ma non devo farla, però ora non posso cancellarla e rimane a conteggio
     * nel totale delle serie»</i>). Una serie della scheda non si toglie da qui, e una spuntata è successa.
     */
    public boolean canBeRemoved() {
        return added && !completed;
    }

    /** The halves of the tick that are full on an exercise done one side at a time: none, one, or both on a done set (28/12). */
    public int halves() {
        return (leftDone ? 1 : 0) + (rightDone ? 1 : 0);
    }

    /** "8 × 62,5 kg" for what was actually logged, with the language's decimal separator. */
    public String describeActual(java.util.Locale locale) {
        return SetDescription.of(reps, weightKg, locale);
    }

    /**
     * Il carico nella scatola del tracker, come si legge nella lingua della pagina: «62,5» in italiano,
     * «60» e non «60,00».
     *
     * <p>Riportato da un telefono: la colonna è {@code NUMERIC(6,2)}, il valore arriva 30.00, e una
     * scatola stretta mostrava «30,0(» - una cifra tagliata a metà, che si legge come un guasto.
     *
     * <p>Con la virgola e non col punto dal 26/09 (ridisegno del tracker). Il campo è di testo da quando
     * in un {@code type="number"} la virgola scritta con la tastiera si perdeva, e il valore era rimasto
     * col punto: sopra, piccolo, il piano diceva «62,5», e sotto, grande, la scatola «62.5» - lo stesso
     * numero scritto in due modi uno sopra l'altro. Il server legge l'una e l'altra
     * ({@code SetFields}), quindi salvare senza toccarla non cambia il carico
     * ({@code TheLoadInTheBoxSavesAsItWasTest}).
     */
    public String weightForInput(java.util.Locale locale) {
        return SetDescription.kg(weightKg, locale);
    }

    /**
     * Il carico previsto come lo stampa la scatola: "60" e "62,5", non "60,00" né "62.5".
     *
     * <p>La colonna è {@code NUMERIC(6,2)} e il numero arriva con due decimali che non dicono niente
     * su un carico tondo. Qui sta sopra al numero scritto, in corpo piccolo, quindi "60,00" sarebbe
     * anche più largo della scatola; ed è testo, quindi prende la virgola della lingua, come il
     * valore dentro alla scatola ({@link #weightForInput}).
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
