package app.hybrx.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One workout, as the tracker and its finished recap read it.
 *
 * @param aiSummary the coach's cached analysis of the whole session, safe HTML; null until the
 *                  workout is finished
 * @param statedMinutes how long the athlete says it lasted, for a workout written up afterwards;
 *                  null when the clock decides (S-080)
 * @param sport     lo sport della seduta: la palestra, o quello di una scheda a blocchi (V154, 09/10)
 * @param blocks    i blocchi di una seduta a blocchi; vuoto per la palestra
 */
public record WorkoutSessionView(UUID id, String planName,
        Instant startedAt, Instant finishedAt, String notes, String aiSummary,
        List<WorkoutExerciseLogView> exercises, Integer statedMinutes, app.hybrx.model.SportType sport,
        List<WorkoutBlockLogView> blocks) {

    /** Una seduta di palestra: le viste costruite prima del 09/10, nelle prove. */
    public WorkoutSessionView(UUID id, String planName, Instant startedAt, Instant finishedAt, String notes,
            String aiSummary, List<WorkoutExerciseLogView> exercises, Integer statedMinutes) {
        this(id, planName, startedAt, finishedAt, notes, aiSummary, exercises, statedMinutes,
                app.hybrx.model.SportType.STRENGTH, List.of());
    }

    /** Se si disegna il tracker a blocchi: lo sport non e' la palestra. */
    public boolean usesBlocks() {
        return sport != null && sport.usesBlocks();
    }

    public boolean isFinished() {
        return finishedAt != null;
    }

    /** Only the exercises that were actually trained, for the recap. */
    public List<WorkoutExerciseLogView> exercisesTrained() {
        return exercises.stream().filter(WorkoutExerciseLogView::wasTrained).toList();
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
     * <p>On a finished workout it is the recorded duration, under «Durata» in the head: the figure
     * ticking upwards during the session is the one the athlete finds there at the end, or they watch
     * one number for an hour and are shown another. Since 26/09 it is the only place the recap says
     * how long: «62 min» beside «Cosa hai fatto» said the same thing a second time, in another shape.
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

    /** Le serie spuntate, o su una seduta a blocchi le ripetute: il numero grande del contatore. */
    public long completedSets() {
        if (usesBlocks()) {
            return blocks.stream().mapToLong(WorkoutBlockLogView::done).sum();
        }
        return exercises.stream().flatMap(e -> e.sets().stream())
                .filter(WorkoutSetLogView::completed).count();
    }

    public long totalSets() {
        if (usesBlocks()) {
            return blocks.stream().mapToLong(block -> block.reps().size()).sum();
        }
        return exercises.stream().mapToLong(e -> e.sets().size()).sum();
    }

    /** Il primo blocco con una ripetuta ancora da spuntare: il trattino largo della barra, come per gli esercizi. */
    public WorkoutBlockLogView firstUnfinishedBlock() {
        return blocks.stream().filter(block -> !block.allDone()).findFirst().orElse(null);
    }

    /** Il primo esercizio con una serie ancora da spuntare: il trattino largo della barra in cima. Null a seduta finita. */
    public WorkoutExerciseLogView firstUnfinishedExercise() {
        return exercises.stream().filter(exercise -> !exercise.allSetsDone()).findFirst().orElse(null);
    }
}
