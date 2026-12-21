package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;

/**
 * La scheda di palestra salvata nell'editor della bozza (04/12, DA-FARE §120): le voci come carte della creazione
 * ({@code plan-create :: exerciseEditor}), e accanto gli id delle voci e delle serie, nello stesso ordine, che «Applica a
 * questa» rimanda per riscriverle ({@code TrainingPlanService.rewriteGym}). Una voce senza serie ha una serie vuota senza
 * id; una scheda vuota una carta vuota senza id.
 *
 * <p>Letta dalla vista della scheda ({@link TrainingPlanView#gymDraft()}) e non messa nel modello dal controller: il
 * frammento della scheda lo rendono anche le risposte ai comandi, e ognuna l'avrebbe dovuta ricordare.
 *
 * @param draft  le carte, nell'ordine della scheda
 * @param ids    l'id di ogni voce, null per la carta vuota
 * @param setIds per ogni voce l'id di ogni serie, null per la serie vuota
 */
public record SavedGymDraft(PlanDraftView draft, List<UUID> ids, List<List<UUID>> setIds) {

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate; gli id possono essere null. */
    public SavedGymDraft {
        ids = Collections.unmodifiableList(new ArrayList<>(ids));
        List<List<UUID>> copied = new ArrayList<>();
        setIds.forEach(sets -> copied.add(Collections.unmodifiableList(new ArrayList<>(sets))));
        setIds = Collections.unmodifiableList(copied);
    }

    /**
     * La bozza com'era scritta, dopo un rifiuto di «Applica a questa» o di «Crea una nuova»: le carte del modulo, con i loro id,
     * e la frase in cima. Un numero che non si legge torna vuoto: i campi hanno la forma del server ({@code pattern}), quindi
     * con lo script il browser lo ferma prima, e quello che il server rifiuta è un numero leggibile fuori scala, che torna.
     */
    public static SavedGymDraft typed(PlanSaveForm form) {
        List<ScannedExercise> exercises = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        List<List<UUID>> setIds = new ArrayList<>();
        for (PlanSaveForm.ExerciseRow row : form.getExercises() == null ? List.<PlanSaveForm.ExerciseRow>of() : form.getExercises()) {
            if (row == null) {
                continue;
            }
            List<ScannedSet> sets = new ArrayList<>();
            List<UUID> mine = new ArrayList<>();
            for (PlanSaveForm.SetRow set : row.getSets() == null ? List.<PlanSaveForm.SetRow>of() : row.getSets()) {
                if (set == null) {
                    continue;
                }
                String[] rest = set.getRestSeconds() == null ? new String[0] : set.getRestSeconds().strip().split("/");
                sets.add(new ScannedSet(set.getReps(), weight(set.getWeightKg()), rest.length > 0 ? seconds(rest[0]) : null,
                        rest.length > 1 ? seconds(rest[1]) : null));
                mine.add(set.getId());
            }
            if (sets.isEmpty()) {
                sets.add(new ScannedSet(null, null, null));
                mine.add(null);
            }
            exercises.add(new ScannedExercise(row.getName(), sets, row.getNotes(), row.getCatalogId(), row.getMuscle(),
                    Boolean.TRUE.equals(row.getSingleLimb()), app.myono.model.Effort.ofForm(row.getEffort())));
            ids.add(row.getId());
            setIds.add(mine);
        }
        if (exercises.isEmpty()) {
            return new SavedGymDraft(PlanDraftView.blank(), Collections.singletonList(null),
                    List.of(Collections.singletonList(null)));
        }
        return new SavedGymDraft(new PlanDraftView(form.getName(), null, exercises), ids, setIds);
    }

    private static java.math.BigDecimal weight(String typed) {
        try {
            return typed == null || typed.isBlank() ? null : new java.math.BigDecimal(typed.strip().replace(',', '.'));
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    private static Short seconds(String typed) {
        try {
            return typed == null || typed.isBlank() ? null : Short.valueOf(typed.strip());
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    /** Le voci di una scheda di palestra come carte della bozza. */
    public static SavedGymDraft of(TrainingPlanView plan) {
        List<PlanExerciseView> lines = plan.exercises() == null ? List.of() : plan.exercises();
        if (lines.isEmpty()) {
            return new SavedGymDraft(PlanDraftView.blank(), Collections.singletonList(null),
                    List.of(Collections.singletonList(null)));
        }
        List<ScannedExercise> exercises = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        List<List<UUID>> setIds = new ArrayList<>();
        for (PlanExerciseView line : lines) {
            List<ScannedSet> sets = new ArrayList<>();
            List<UUID> mine = new ArrayList<>();
            for (PlanSetView set : line.sets() == null ? List.<PlanSetView>of() : line.sets()) {
                sets.add(new ScannedSet(set.reps(), set.weightKg(), set.restSeconds(), set.restUpToSeconds()));
                mine.add(set.id());
            }
            if (sets.isEmpty()) {
                sets.add(new ScannedSet(null, null, null));
                mine.add(null);
            }
            exercises.add(new ScannedExercise(line.name(), sets, line.notes(), line.catalogId(), line.muscle(),
                    line.singleLimb(), line.effort()));
            ids.add(line.id());
            setIds.add(mine);
        }
        return new SavedGymDraft(new PlanDraftView(plan.name(), null, exercises), ids, setIds);
    }
}
