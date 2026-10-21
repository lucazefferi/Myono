package app.hybrx.dto;

import java.util.List;
import java.util.UUID;

/**
 * One exercise as tracked in one session, and its logged sets.
 *
 * @param aiFeedback the coach's cached comment on this exercise's deviations, already rendered to
 *                   safe HTML — null until asked for, or when there is nothing to comment on
 * @param addedDuringSession true when the athlete added this exercise mid-workout rather than
 *                   inheriting it from the schedule. È come è nato e non cambia più: lo dice anche
 *                   nello storico di una seduta in cui poi l'esercizio è stato tenuto nella scheda
 * @param leftOut    tolto per questa seduta: gambe pesanti prima di una corsa dura ({@code HeavyLegs})
 * @param replacedFrom il nome della scheda quando qui è stato sostituito con uno più leggero, o null
 * @param offersToKeep se sotto la carta compare «Memorizza per prossime sedute»: esercizio aggiunto, o
 *                   della scheda con una serie aggiunta
 * @param keepInPlan  quella spunta, messa
 * @param catalogId   l'esercizio del catalogo a cui è collegato, o null (04/10): il campo nascosto accanto al nome di
 *                   un esercizio aggiunto in palestra
 * @param concluded   concluso con «Concludi e salva esercizio» (21/10): la carta si legge e non si scrive
 */
public record WorkoutExerciseLogView(UUID id, String exerciseName, String note, String aiFeedback,
        boolean addedDuringSession,
        java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending,
        List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom,
        boolean offersToKeep, boolean keepInPlan, String catalogId, UUID planExerciseId, Boolean painEased,
        boolean concluded) {

    /** Non concluso: le viste costruite prima del 21/10, nelle prove. */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note, String aiFeedback,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending,
            List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom, boolean offersToKeep,
            boolean keepInPlan, String catalogId, UUID planExerciseId, Boolean painEased) {
        this(id, exerciseName, note, aiFeedback, addedDuringSession, coachRaiseStepKg, coachRaisePending, sets,
                leftOut, replacedFrom, offersToKeep, keepInPlan, catalogId, planExerciseId, painEased, false);
    }

    /**
     * Senza la voce della scheda e la scelta del dolore (06/10): le viste costruite prima, nelle prove.
     */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note, String aiFeedback,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending,
            List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom, boolean offersToKeep,
            boolean keepInPlan, String catalogId) {
        this(id, exerciseName, note, aiFeedback, addedDuringSession, coachRaiseStepKg, coachRaisePending, sets,
                leftOut, replacedFrom, offersToKeep, keepInPlan, catalogId, null, null);
    }

    /**
     * Senza la riga «Memorizza per prossime sedute»: le prove e le carte che non la chiedono. La
     * condizione vera la calcola il modello ({@code WorkoutExerciseLog.offersToKeep}).
     */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note, String aiFeedback,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg,
            boolean coachRaisePending, List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom) {
        this(id, exerciseName, note, aiFeedback, addedDuringSession, coachRaiseStepKg,
                coachRaisePending, sets, leftOut, replacedFrom, addedDuringSession, false, null);
    }

    /** Un esercizio come si fa di solito: non tolto, non sostituito. */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note, String aiFeedback,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg,
            boolean coachRaisePending, List<WorkoutSetLogView> sets) {
        this(id, exerciseName, note, aiFeedback, addedDuringSession, coachRaiseStepKg,
                coachRaisePending, sets, false, null);
    }

    /** True when the coach raised this exercise's load — what draws the raise arrow. */
    public boolean coachRaised() {
        return coachRaiseStepKg != null;
    }

    /**
     * Il passo come lo scrive l'atleta: «2,5» in italiano, «2.5» in inglese, e mai «2,50».
     *
     * <p>La lingua serve perché la frase in cui finisce è una frase — <i>"il coach consiglia di
     * salire di 2,5 kg"</i> — e un numero col punto in mezzo a una frase italiana si legge come una
     * cifra copiata da un altro posto. Il resto dell'applicazione lo fa già: i carichi nelle
     * scatole, il trend, il peso.
     */
    public String coachRaiseLabel(java.util.Locale locale) {
        return SetDescription.kg(coachRaiseStepKg, locale);
    }

    /** Whether anything in this exercise was actually done differently from the plan. */
    public boolean hasDeviation() {
        return sets.stream().anyMatch(WorkoutSetLogView::isDeviated);
    }

    /** The sets actually ticked off, for the recap of a finished workout. */
    public List<WorkoutSetLogView> setsDone() {
        return sets.stream().filter(WorkoutSetLogView::completed).toList();
    }

    /**
     * Tutte le serie spuntate: è il segno accanto al nome che dice «questo è fatto».
     *
     * <p><i>«Quando ho spuntato tutte le serie deve esserci un'icona vicino al nome esercizio per
     * far capire fatto.»</i> Con le carte chiuse - e in esecuzione lo sono tutte tranne quella su
     * cui si sta lavorando - l'unica cosa che si vede di un esercizio è il suo nome, e non c'era
     * nulla che distinguesse quello finito da quello nemmeno cominciato.
     *
     * <p>Un esercizio senza serie non è fatto: sarebbe vero per definizione su una lista vuota, e
     * un segno di conferma su qualcosa che non esiste è la forma peggiore di questa risposta.
     */
    public boolean allSetsDone() {
        return !sets.isEmpty() && sets.stream().allMatch(WorkoutSetLogView::completed);
    }

    /** Quante serie sono spuntate: il «2» di «2/3» sulla carta chiusa. */
    public int doneCount() {
        return (int) sets.stream().filter(WorkoutSetLogView::completed).count();
    }

    /** Quante serie ha l'esercizio: il «3» di «2/3» sulla carta chiusa. */
    public int setCount() {
        return sets.size();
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
     *
     * <p>Formatted here, not in the template. {@code #numbers.formatDecimal} with no decimals turns a
     * 17.5 kg dumbbell into "18", and with one decimal it turns 50 into "50,0" - so the template
     * cannot get both right with one call. The one text of a load does, with the language's comma.
     */
    public String topWeight(java.util.Locale locale) {
        return setsDone().stream()
                .map(WorkoutSetLogView::weightKg)
                .filter(java.util.Objects::nonNull)
                .max(java.math.BigDecimal::compareTo)
                .map(top -> SetDescription.kg(top, locale))
                .orElse(null);
    }
}
