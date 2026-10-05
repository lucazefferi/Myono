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
 * @param linkedBy  chi l'ha collegato, o l'atleta che l'ha scollegato (05/10, lotto 5): non va al modello nemmeno lui
 */
public record PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets,
        @JsonIgnore String catalogId, @JsonIgnore app.hybrx.model.CatalogLinkedBy linkedBy) {

    /** Senza chi l'ha collegato: le pagine che non mostrano «collegato a». */
    public PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets, String catalogId) {
        this(id, name, notes, sets, catalogId, catalogId == null ? null : app.hybrx.model.CatalogLinkedBy.CHOICE);
    }

    /** Se l'atleta ha detto «nessuno di questi»: allora la scheda non propone di collegarlo di nuovo. */
    public boolean unlinkedByTheAthlete() {
        return catalogId == null && linkedBy == app.hybrx.model.CatalogLinkedBy.ATHLETE;
    }
}
