package app.hybrx.dto;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** One exercise and its sets, in order. */
public record PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets) {

}
