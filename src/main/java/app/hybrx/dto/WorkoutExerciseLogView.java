package app.hybrx.dto;

import java.util.List;
import java.util.UUID;

/**
 * One exercise as tracked in one session, and its logged sets.
 *
 * @param aiFeedback the coach's cached comment on this exercise's deviations, already rendered to
 *                   safe HTML — null until asked for, or when there is nothing to comment on
 * @param addedDuringSession true when the athlete added this exercise mid-workout rather than
 *                   inheriting it from the schedule. What follows from it: it carries no planned
 *                   figures to deviate from, it is not written back to the schedule at the end, and
 *                   it is what the "keep these?" prompt offers
 */
public record WorkoutExerciseLogView(UUID id, String exerciseName, String note, String aiFeedback,
        boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending,
        List<WorkoutSetLogView> sets) {

    /** True when the coach raised this exercise's load — what draws the 💪+ badge. */
    public boolean coachRaised() {
        return coachRaiseStepKg != null;
    }

    /** The step as a plain "+2,5" style number for the prompt, without trailing zeros. */
    public String coachRaiseLabel() {
        return coachRaiseStepKg == null ? null
                : coachRaiseStepKg.stripTrailingZeros().toPlainString();
    }

    /**
     * Se questo esercizio ha una colonna per il carico.
     *
     * <p>Su un esercizio a corpo libero la scatola dei chili resta vuota per tutte le serie, su
     * tutte le sedute: un terzo della riga occupato da un campo che non si compila mai, e da
     * centrare col pollice fra una serie e l'altra.
     *
     * <p>La via di ritorno c'è e sta nel modulo «aggiungi una serie», che i tre campi li offre
     * sempre: segnato un carico anche su una sola serie — la trazione con la cintura, il giorno che
     * capita — la colonna ricompare per tutto l'esercizio e le altre righe si possono riempire.
     * <b>Deliberatamente</b> così invece di una colonna sempre presente: il caso normale è la
     * colonna vuota, il caso raro è il peso aggiunto, e il costo lo paga il raro.
     *
     * <p>Un esercizio aggiunto in palestra la colonna ce l'ha sempre: non ha nessun piano da cui
     * dedurre che il carico non serva.
     */
    public boolean usesWeight() {
        return addedDuringSession
                || sets.stream()
                        .anyMatch(set -> set.plannedWeightKg() != null || set.weightKg() != null);
    }

    /** Whether anything in this exercise was actually done differently from the plan. */
    public boolean hasDeviation() {
        return sets.stream().anyMatch(WorkoutSetLogView::isDeviated);
    }

    /** The sets actually ticked off, for the recap of a finished workout. */
    public List<WorkoutSetLogView> setsDone() {
        return sets.stream().filter(WorkoutSetLogView::completed).toList();
    }

    /** Whether anything at all was done here, so the recap can leave a skipped exercise out. */
    public boolean wasTrained() {
        return sets.stream().anyMatch(WorkoutSetLogView::completed);
    }

    /**
     * The heaviest weight ticked off, for the recap's one-line summary of the exercise.
     *
     * <p>The top set is what an athlete quotes about a session — "panca 3 per 8 a 60" — and it is
     * what tells them at a glance whether they went up. Null for a bodyweight exercise, where there
     * is no weight to be heaviest.
     */
    public String topWeight() {
        return setsDone().stream()
                .map(WorkoutSetLogView::weightKg)
                .filter(java.util.Objects::nonNull)
                .max(java.math.BigDecimal::compareTo)
                // Formatted here, not in the template. #numbers.formatDecimal with no decimals turns
                // a 17.5 kg dumbbell into "18", and with one decimal it turns 50 into "50,0" - so the
                // template cannot get both right with one call. Stripping the zeros does.
                .map(top -> top.stripTrailingZeros().toPlainString())
                .orElse(null);
    }
}
