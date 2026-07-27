package app.koraei.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One workout, as the tracker and its finished recap read it.
 *
 * @param aiSummary the coach's cached analysis of the whole session, safe HTML; null until the
 *                  workout is finished
 */
public record WorkoutSessionView(UUID id, UUID planId, String planName,
        Instant startedAt, Instant finishedAt, String notes, String aiSummary,
        List<WorkoutExerciseLogView> exercises) {

    public boolean isFinished() {
        return finishedAt != null;
    }

    public long completedSets() {
        return exercises.stream().flatMap(e -> e.sets().stream())
                .filter(WorkoutSetLogView::completed).count();
    }

    public long totalSets() {
        return exercises.stream().mapToLong(e -> e.sets().size()).sum();
    }

    /** How many exercises had at least one set logged differently from the plan. */
    public long deviatedExerciseCount() {
        return exercises.stream().filter(WorkoutExerciseLogView::hasDeviation).count();
    }
}
