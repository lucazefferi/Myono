package app.hybrx.dto;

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

    /**
     * The exercises added mid-workout, which the prompt at the end offers to keep.
     *
     * <p>Lo stesso conto che fa {@code WorkoutSession.awaitingAdoption()} per decidere se mostrare
     * quel cartello. Deve restare lo stesso: quando qui c'era un filtro in piu' - salta quelli gia'
     * collegati alla scheda, per la casella "aggiungila anche alla scheda" che stava sul modulo di
     * aggiunta - la domanda si accendeva su un elenco vuoto.
     */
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

    /**
     * When the workout started, in epoch milliseconds, for the counter in the tracker.
     *
     * <p>A number rather than a formatted time because the only reader is a script, and a script
     * parsing a printed date is a script that breaks the first time somebody changes the format.
     */
    public long startedAtEpochMs() {
        return startedAt.toEpochMilli();
    }

    /**
     * How long this workout has lasted, as {@code h:mm:ss}.
     *
     * <p>Rendered by the server so the counter reads correctly before any script runs, and stays
     * correct if none ever does. On a finished workout this is the final duration and nothing moves
     * it; while it is running it is the time up to this render, and app.js takes over from there.
     *
     * <p>The same subtraction {@link #minutes()} makes, deliberately: the figure ticking upwards
     * during the session has to be the one that ends up in the recap, or the athlete watches one
     * number for an hour and is shown another at the end.
     *
     * <p>Clamped at zero. An athlete correcting the start time can type one in the future, and a
     * counter running backwards is a bug that looks like a haunting.
     */
    public String elapsedLabel() {
        java.time.Duration spent = java.time.Duration.between(
                startedAt, finishedAt != null ? finishedAt : Instant.now());
        long seconds = Math.max(0L, spent.getSeconds());
        return "%d:%02d:%02d".formatted(seconds / 3600, (seconds % 3600) / 60, seconds % 60);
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
