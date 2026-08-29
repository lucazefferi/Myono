package app.hybrx.dto;

import java.util.UUID;

/**
 * What happened when the athlete pressed "Esegui Scheda".
 *
 * <p>Three outcomes, and they are three different things to say. The workout started. It did not,
 * because one is already open — which is not a failure but a rule, and the athlete has to be told
 * which workout is in the way and given the way back to it. Or the schedule was not there at all,
 * which for a schedule reached through its owner's own library means a stale page.
 *
 * <p>A record rather than an {@code Optional<UUID>}, which is what this was. An empty optional could
 * only mean "no", and the caller had one answer for two questions: an athlete blocked by a workout
 * they had forgotten about was sent back to the library with nothing said.
 *
 * @param sessionId  the workout just created, or null
 * @param blockedBy  the workout already open that stopped this one, or null
 */
public record WorkoutStart(UUID sessionId, RunningWorkout blockedBy) {

    public static WorkoutStart started(UUID sessionId) {
        return new WorkoutStart(sessionId, null);
    }

    public static WorkoutStart blockedBy(RunningWorkout open) {
        return new WorkoutStart(null, open);
    }

    /** Neither started nor blocked: there was no such schedule to run. */
    public static WorkoutStart noSuchPlan() {
        return new WorkoutStart(null, null);
    }

    public boolean started() {
        return sessionId != null;
    }

    public boolean wasBlocked() {
        return blockedBy != null;
    }
}
