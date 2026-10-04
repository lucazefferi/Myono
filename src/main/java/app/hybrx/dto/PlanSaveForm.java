package app.hybrx.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Every editable field on the schedule builder, submitted together.
 *
 * <p>The page used to carry a Save button per row: one for the schedule's name, one under each
 * exercise, one on every set. Editing a session of five exercises with four sets each meant
 * twenty-six presses and twenty-six round trips, each one re-rendering the whole builder — and
 * changing three weights in a row meant three chances to walk away with the third unsaved.
 * One form, one button at the end.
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
     * Perché questa scheda, quando l'ha scritta Hybrx.
     *
     * <p>Viaggia in un campo nascosto della creazione guidata e non si modifica: è quello che il
     * coach ha detto, e un testo che l'atleta può riscrivere smette di essere quello. Vuoto su ogni
     * altra strada, dove non c'è nessuna spiegazione da portare.
     */
    private String summary;

    /**
     * True only for the complete builder form. Tiny fallback action forms are not an authoritative
     * picture of the whole schedule, so omissions in them must never mean deletion.
     */
    private boolean snapshot;

    /**
     * One entry per exercise on the page, in the order it was drawn.
     *
     * <p>Initialised, and with a setter, because Spring's binder grows a list only when it can
     * read the current one. A null list here means the whole submission binds to nothing and the
     * save silently does nothing — the failure mode that looks exactly like the bug this replaces.
     */
    private List<ExerciseRow> exercises = new ArrayList<>();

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

    public boolean isSnapshot() {
        return snapshot;
    }

    public void setSnapshot(boolean snapshot) {
        this.snapshot = snapshot;
    }

    public List<ExerciseRow> getExercises() {
        return exercises;
    }

    public void setExercises(List<ExerciseRow> exercises) {
        this.exercises = exercises;
    }

    /** One exercise: what it is called, its note, and the sets under it. */
    public static class ExerciseRow {

        private UUID id;
        private String name;
        /** L'id del catalogo scelto dalla lista, o null: lo controlla {@code CatalogLink}, non il modulo. */
        private String catalogId;
        private String notes;
        private List<SetRow> sets = new ArrayList<>();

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
            this.sets = sets;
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
