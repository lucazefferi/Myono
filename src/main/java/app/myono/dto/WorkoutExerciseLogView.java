package app.myono.dto;

import java.util.List;
import java.util.UUID;

/**
 * One exercise as tracked in one session, and its logged sets.
 *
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
 * @param concluded   concluso (21/10; dal 24/10 dalla spunta dell'ultima serie): la carta si legge e non si scrive
 * @param singleLimb  «Braccio singolo» / «Gamba singola» spuntata (V280, 10/12): due spunte per serie, ripetizioni per lato
 * @param noteKept    «Memorizza appunto» spuntata (V280): la nota torna nelle prossime sedute della scheda
 * @param variant     the variant it is done in (V302, 23/12), or null: read under the name, and a history of its own
 */
public record WorkoutExerciseLogView(UUID id, String exerciseName, String note,
        boolean addedDuringSession,
        java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending,
        List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom,
        boolean offersToKeep, boolean keepInPlan, String catalogId, UUID planExerciseId, Boolean painEased,
        boolean concluded, boolean singleLimb, boolean noteKept, String variant) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WorkoutExerciseLogView {
        sets = sets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
    }

    /** Without a variant: the views built before V302, in the tests. */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note, boolean addedDuringSession,
            java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending, List<WorkoutSetLogView> sets,
            boolean leftOut, String replacedFrom, boolean offersToKeep, boolean keepInPlan, String catalogId,
            UUID planExerciseId, Boolean painEased, boolean concluded, boolean singleLimb, boolean noteKept) {
        this(id, exerciseName, note, addedDuringSession, coachRaiseStepKg, coachRaisePending, sets, leftOut,
                replacedFrom, offersToKeep, keepInPlan, catalogId, planExerciseId, painEased, concluded, singleLimb,
                noteKept, null);
    }

    /** Which exercise it is for the history: the key of the records ({@link ExerciseKey}). */
    public ExerciseKey key() {
        return ExerciseKey.ofLine(catalogId, exerciseName, variant);
    }

    /** Both arms or both legs together: views built before V280, in the tests. */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note, boolean addedDuringSession,
            java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending, List<WorkoutSetLogView> sets,
            boolean leftOut, String replacedFrom, boolean offersToKeep, boolean keepInPlan, String catalogId,
            UUID planExerciseId, Boolean painEased, boolean concluded) {
        this(id, exerciseName, note, addedDuringSession, coachRaiseStepKg, coachRaisePending, sets, leftOut,
                replacedFrom, offersToKeep, keepInPlan, catalogId, planExerciseId, painEased, concluded, false, false);
    }

    /** Non concluso: le viste costruite prima del 21/10, nelle prove. */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending,
            List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom, boolean offersToKeep,
            boolean keepInPlan, String catalogId, UUID planExerciseId, Boolean painEased) {
        this(id, exerciseName, note, addedDuringSession, coachRaiseStepKg, coachRaisePending, sets,
                leftOut, replacedFrom, offersToKeep, keepInPlan, catalogId, planExerciseId, painEased, false);
    }

    /**
     * Senza la voce della scheda e la scelta del dolore (06/10): le viste costruite prima, nelle prove.
     */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg, boolean coachRaisePending,
            List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom, boolean offersToKeep,
            boolean keepInPlan, String catalogId) {
        this(id, exerciseName, note, addedDuringSession, coachRaiseStepKg, coachRaisePending, sets,
                leftOut, replacedFrom, offersToKeep, keepInPlan, catalogId, null, null);
    }

    /**
     * Senza la riga «Memorizza per prossime sedute»: le prove e le carte che non la chiedono. La
     * condizione vera la calcola il modello ({@code WorkoutExerciseLog.offersToKeep}).
     */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg,
            boolean coachRaisePending, List<WorkoutSetLogView> sets, boolean leftOut, String replacedFrom) {
        this(id, exerciseName, note, addedDuringSession, coachRaiseStepKg,
                coachRaisePending, sets, leftOut, replacedFrom, addedDuringSession, false, null);
    }

    /** Un esercizio come si fa di solito: non tolto, non sostituito. */
    public WorkoutExerciseLogView(UUID id, String exerciseName, String note,
            boolean addedDuringSession, java.math.BigDecimal coachRaiseStepKg,
            boolean coachRaisePending, List<WorkoutSetLogView> sets) {
        this(id, exerciseName, note, addedDuringSession, coachRaiseStepKg,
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

    /**
     * What was done differently from the plan, for the balloon of the hand that writes (29/12, Davide: «fa vedere cosa c'era prima
     * e cosa è stato messo dopo con freccia»): one line per change, with the sets that share it. Only where the plan said
     * something: a load written where it asked none is the plan filled in, not changed.
     */
    public List<Change> changes(java.util.Locale locale) {
        java.util.Map<List<String>, List<Integer>> found = new java.util.LinkedHashMap<>();
        note(found, "plan.field.repsShort", WorkoutSetLogView::repsDiffer, WorkoutSetLogView::plannedReps,
                WorkoutSetLogView::reps);
        note(found, "plan.field.weight", WorkoutSetLogView::weightDiffers, set -> set.plannedWeightForDisplay(locale),
                set -> set.weightForInput(locale));
        note(found, "plan.field.restShort", WorkoutSetLogView::restDiffers, WorkoutSetLogView::plannedRestLabel,
                set -> set.restSeconds() == null ? null : set.restSeconds().toString());
        return found.entrySet().stream().map(each -> new Change(each.getKey().get(0), each.getKey().get(1),
                each.getKey().get(2), each.getValue().size() == sets.size() ? null
                        : each.getValue().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "))))
                .toList();
    }

    private void note(java.util.Map<List<String>, List<Integer>> found, String label,
            java.util.function.Predicate<WorkoutSetLogView> differs,
            java.util.function.Function<WorkoutSetLogView, String> planned,
            java.util.function.Function<WorkoutSetLogView, String> done) {
        for (int i = 0; i < sets.size(); i++) {
            WorkoutSetLogView set = sets.get(i);
            if (differs.test(set)) {
                String now = done.apply(set);
                found.computeIfAbsent(List.of(label, planned.apply(set), now == null || now.isBlank() ? "—" : now),
                        key -> new java.util.ArrayList<>()).add(i + 1);
            }
        }
    }

    /**
     * One change from the plan.
     *
     * @param label the message key of what changed: repetitions, load, rest
     * @param from  what the plan asked
     * @param to    what was done, «—» when it was emptied
     * @param sets  the sets it is on, «1, 3»; null when it is on all of them
     */
    public record Change(String label, String from, String to, String sets) {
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

    /**
     * «4 × 4-6» beside the name (21/12, the mock B of the execution), when every set asks the same repetitions; null when
     * they differ or the card asks none.
     */
    public String planGlance() {
        if (sets.isEmpty() || sets.get(0).plannedReps() == null || sets.get(0).plannedReps().isBlank()) {
            return null;
        }
        String reps = sets.get(0).plannedReps().strip();
        boolean same = sets.stream().allMatch(set -> set.plannedReps() != null && reps.equals(set.plannedReps().strip()));
        return same ? sets.size() + " × " + reps : null;
    }

    /** The set to do now (21/12): the first one not ticked, by its place; -1 when every set is done. */
    public int nextSetIndex() {
        for (int i = 0; i < sets.size(); i++) {
            if (!sets.get(i).completed()) {
                return i;
            }
        }
        return -1;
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
     * Il totale dei kg sollevati: ripetizioni per carico, delle sole serie spuntate (Luca, 21/10: <i>«ogni esercizio
     * deve mostrare nella card il totale dei kg sollevati»</i>). Una serie non spuntata non conta, anche con i numeri
     * seminati dal piano; una senza carico o senza ripetizioni leggibili nemmeno. Delle ripetizioni scritte come
     * forbice («8-10») conta la prima, come per la progressione: dice quante ne sono state fatte almeno.
     *
     * <p>Scritto qui e non nel template, con il separatore delle migliaia della lingua: «1.620» in italiano, «1,620» in
     * inglese, e al più un decimale («187,5»).
     *
     * <p>A braccio o gamba singola le ripetizioni sono per lato, e il totale conta tutti e due (10/12).
     *
     * @return il totale, o null quando non c'è niente da sommare (un esercizio a corpo libero, o non fatto)
     */
    public String liftedLabel(java.util.Locale locale) {
        java.math.BigDecimal total = setsDone().stream()
                .filter(set -> set.weightKg() != null && set.reps() != null)
                .map(set -> {
                    java.util.regex.Matcher reps = LEADING_REPS.matcher(set.reps());
                    return reps.find() ? set.weightKg().multiply(new java.math.BigDecimal(reps.group(1))) : null;
                })
                .filter(java.util.Objects::nonNull)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        if (singleLimb) {
            total = total.multiply(java.math.BigDecimal.TWO);
        }
        if (total.signum() <= 0) {
            return null;
        }
        java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance(locale);
        format.setMaximumFractionDigits(1);
        format.setGroupingUsed(true);
        return format.format(total);
    }

    /** Le ripetizioni all'inizio del testo: «10», «8-10», «8 rip». */
    private static final java.util.regex.Pattern LEADING_REPS = java.util.regex.Pattern.compile("^\\s*(\\d{1,4})");
}
