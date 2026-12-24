package app.myono.dto;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One exercise and its sets, in order.
 *
 * @param catalogId l'esercizio del catalogo a cui è collegato, o null (04/10): il campo nascosto accanto al nome nella
 *                  carta della scheda. Non va al modello ({@code CoachOperations.getGymPlans}): un id è un
 *                  gettone pagato per niente, e il nome dice già tutto
 * @param muscle    il gruppo muscolare scelto dall'atleta per un esercizio scritto a mano (V281, 10/12), o null
 * @param singleLimb a braccio o gamba singola, come dice la scheda (V282, 11/12)
 * @param variant   the variant the last workout did it in (V302, 23/12), or null: a history of its own, and the model
 *                  reads it beside the name
 */
public record PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets,
        @JsonIgnore String catalogId, @JsonIgnore String muscle, @JsonIgnore boolean singleLimb, @JsonIgnore Short effort,
        @JsonInclude(JsonInclude.Include.NON_NULL) String variant) {

    /** Without a variant: the rows built before V302, and the tests. */
    public PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets, String catalogId, String muscle,
            boolean singleLimb, Short effort) {
        this(id, name, notes, sets, catalogId, muscle, singleLimb, effort, null);
    }

    /** Which exercise it is for the history: the key of the records ({@link ExerciseKey}). */
    public ExerciseKey key() {
        return ExerciseKey.ofLine(catalogId, name, variant);
    }

    /** The name with its variant in one line, as the card reads it; the name alone without one. Not a field of the JSON. */
    public String named() {
        return app.myono.model.ExerciseVariant.named(name, variant);
    }

    /** Without a chosen group or one side: every row of the catalogue, and the tests. */
    public PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets, String catalogId) {
        this(id, name, notes, sets, catalogId, null, false, null);
    }

    /** Without how hard it is pushed (21/12): a row with no target. */
    public PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets, String catalogId, String muscle,
            boolean singleLimb) {
        this(id, name, notes, sets, catalogId, muscle, singleLimb, null);
    }

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PlanExerciseView {
        sets = sets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
    }

    /**
     * La prima serie in una riga, per la riga stretta della scheda (04/12): «8 × 60 kg», «8 rip.», «60 kg», o null senza
     * serie o senza numeri.
     */
    public String glance(java.util.Locale locale) {
        if (sets == null || sets.isEmpty()) {
            return null;
        }
        PlanSetView first = sets.get(0);
        String reps = first.reps() == null || first.reps().isBlank() ? null : first.reps().strip();
        String kg = first.weightKg() == null ? null : SetDescription.kg(first.weightKg(), locale) + " kg";
        if (reps != null && kg != null) {
            return reps + " × " + kg;
        }
        return reps != null ? reps + " rip." : kg;
    }
}
