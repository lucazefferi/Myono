package app.myono.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The fields of the schedule page as one of its forms sends them.
 *
 * <p>Since 05/10 the page is edited where it is read, and every exercise card is its own form,
 * saved on its own as each field is left: one exercise, {@code exercises[0]}, and its sets. The
 * title is another form with the name alone. A field the form does not carry is left as it is -
 * the plan's name is null from a card - and a row it does not name is never removed.
 *
 * <p>Everything arrives as {@code String}, including the numbers. A blank weight box submits an
 * empty string, and binding that to a {@code BigDecimal} is a 400 before any of this code runs:
 * the athlete would lose an edit to every field they left empty, which on this page is most of
 * them. Parsing is {@code TrainingPlanService}'s job, where "unreadable" or "out of scale" refuses
 * the save and the sheet comes back as it was typed, with the sentence - not a 400, and not a field
 * quietly emptied (26/09).
 *
 * <p>Ids travel with the rows because the server trusts none of them. Every id is looked up under
 * the athlete's own plan before anything is written, so a row naming somebody else's exercise
 * changes nothing at all rather than changing their schedule.
 */
public class PlanSaveForm {

    /** The schedule's name. */
    private String name;

    /**
     * Perché questa scheda, quando l'ha scritta Myono.
     *
     * <p>Viaggia in un campo nascosto della creazione guidata e non si modifica: è quello che il
     * coach ha detto, e un testo che l'atleta può riscrivere smette di essere quello. Vuoto su ogni
     * altra strada, dove non c'è nessuna spiegazione da portare.
     */
    private String summary;

    /**
     * One entry per exercise on the page, in the order it was drawn.
     *
     * <p>Initialised, and with a setter, because Spring's binder grows a list only when it can
     * read the current one. A null list here means the whole submission binds to nothing and the
     * save silently does nothing — the failure mode that looks exactly like the bug this replaces.
     */
    private List<ExerciseRow> exercises = new ArrayList<>();

    /**
     * Se le righe vengono da una foto letta (06/12, V275): un campo nascosto che il controller mette solo dopo una lettura
     * riuscita, perché «Scegli la scheda» la metta fra le importate. Lo scrive il mittente, quindi decide solo il gruppo in
     * cui la scheda si vede: nessun permesso e nessun dato di un altro dipende da lui.
     */
    private boolean imported;

    public boolean isImported() {
        return imported;
    }

    public void setImported(boolean imported) {
        this.imported = imported;
    }

    public String getName() {
        return name;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public void setName(String name) {
        this.name = name;
    }


    public List<ExerciseRow> getExercises() {
        return exercises;
    }

    public void setExercises(List<ExerciseRow> exercises) {
        // A copy, still a list that grows: Spring and the page add rows to it (13/11, SpotBugs EI_EXPOSE_REP2).
        this.exercises = exercises == null ? null : new java.util.ArrayList<>(exercises);
    }

    /** One exercise: what it is called, its note, and the sets under it. */
    public static class ExerciseRow {

        private UUID id;
        private String name;
        /** L'id del catalogo scelto dalla lista, o null: lo controlla {@code CatalogLink}, non il modulo. */
        private String catalogId;
        private String notes;
        /** The muscle group of a hand-written exercise, from its list (10/12); ignored on one linked to the catalogue. */
        private String muscle;
        /** «Braccio singolo» / «Gamba singola» (11/12); null when the form did not ask, and the exercise keeps its own. */
        private Boolean singleLimb;
        /** «Quanto spingere» (21/12): «» no target, «0» to failure, «1»-«5» RIR; null when the form did not ask. */
        private String effort;
        private List<SetRow> sets = new ArrayList<>();

        public String getEffort() {
            return effort;
        }

        public void setEffort(String effort) {
            this.effort = effort;
        }

        public UUID getId() {
            return id;
        }

        public void setId(UUID id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getCatalogId() {
            return catalogId;
        }

        public void setCatalogId(String catalogId) {
            this.catalogId = catalogId;
        }

        public Boolean getSingleLimb() {
            return singleLimb;
        }

        public void setSingleLimb(Boolean singleLimb) {
            this.singleLimb = singleLimb;
        }

        public String getMuscle() {
            return muscle;
        }

        public void setMuscle(String muscle) {
            this.muscle = muscle;
        }

        public String getNotes() {
            return notes;
        }

        public void setNotes(String notes) {
            this.notes = notes;
        }

        public List<SetRow> getSets() {
            return sets;
        }

        public void setSets(List<SetRow> sets) {
            // A copy, still a list that grows: Spring and the page add rows to it (13/11, SpotBugs EI_EXPOSE_REP2).
            this.sets = sets == null ? null : new java.util.ArrayList<>(sets);
        }
    }

    /** One set: reps, load, rest — all optional, all as typed. */
    public static class SetRow {

        private UUID id;
        private String reps;
        private String weightKg;
        private String restSeconds;

        public UUID getId() {
            return id;
        }

        public void setId(UUID id) {
            this.id = id;
        }

        public String getReps() {
            return reps;
        }

        public void setReps(String reps) {
            this.reps = reps;
        }

        public String getWeightKg() {
            return weightKg;
        }

        public void setWeightKg(String weightKg) {
            this.weightKg = weightKg;
        }

        public String getRestSeconds() {
            return restSeconds;
        }

        public void setRestSeconds(String restSeconds) {
            this.restSeconds = restSeconds;
        }
    }
}
