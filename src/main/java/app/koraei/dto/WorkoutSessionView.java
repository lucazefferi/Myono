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
        boolean awaitingAdoption, List<WorkoutExerciseLogView> exercises) {

    public boolean isFinished() {
        return finishedAt != null;
    }

    /** Only the exercises that were actually trained, for the recap. */
    public List<WorkoutExerciseLogView> exercisesTrained() {
        return exercises.stream().filter(WorkoutExerciseLogView::wasTrained).toList();
    }

    /** The exercises added mid-workout, which the prompt at the end offers to keep. */
    public List<WorkoutExerciseLogView> addedExercises() {
        return exercises.stream().filter(WorkoutExerciseLogView::addedDuringSession).toList();
    }

    /**
     * How long the workout lasted, in whole minutes.
     *
     * <p>For the recap. Null while it is still running: a duration that grows every time the page is
     * refreshed is a figure about the reading, not about the training.
     */
    public Long minutes() {
        return finishedAt == null ? null
                : java.time.Duration.between(startedAt, finishedAt).toMinutes();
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
