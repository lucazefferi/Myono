package app.hybrx.dto;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * One exercise and its sets, in order.
 *
 * @param catalogId l'esercizio del catalogo a cui è collegato, o null (04/10): il campo nascosto accanto al nome nel
 *                  foglio «Modifica scheda». Non va al modello ({@code CoachOperations.getGymPlans}): un id è un
 *                  gettone pagato per niente, e il nome dice già tutto
 */
public record PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets,
        @JsonIgnore String catalogId) {
}
