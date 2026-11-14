package app.myono.dto;

import java.util.UUID;

/**
 * What happened when the athlete pressed "Esegui Scheda".
 *
 * <p>Four outcomes, and they are four different things to say. The workout started. It did not,
 * because one is already open — which is not a failure but a rule, and the athlete has to be told
 * which workout is in the way and given the way back to it. It did not, because the schedule has no
 * exercises. Or the schedule was not there at all, which for a schedule reached through its owner's
 * own library means a stale page.
 *
 * <p>A record rather than an {@code Optional<UUID>}, which is what this was. An empty optional could
 * only mean "no", and the caller had one answer for two questions: an athlete blocked by a workout
 * they had forgotten about was sent back to the library with nothing said.
 *
 * @param sessionId  the workout just created, or null
 * @param blockedBy  the workout already open that stopped this one, or null
 * @param planWasEmpty true when the schedule has no exercises, so there was nothing to start
 * @param refusalKey la frase quando il tetto del giorno o il disco quasi pieno la fermano ({@code WorkoutStarts}), o null
 */
public record WorkoutStart(UUID sessionId, RunningWorkout blockedBy, boolean planWasEmpty, String refusalKey) {

    public static WorkoutStart started(UUID sessionId) {
        return new WorkoutStart(sessionId, null, false, null);
    }

    public static WorkoutStart blockedBy(RunningWorkout open) {
        return new WorkoutStart(null, open, false, null);
    }

    /** Neither started nor blocked: there was no such schedule to run. */
    public static WorkoutStart noSuchPlan() {
        return new WorkoutStart(null, null, false, null);
    }

    /**
     * Fermata dal tetto delle sedute del giorno o dal disco quasi pieno (14/11, {@code WorkoutStarts}): si torna alla
     * scheda con la frase, come per una scheda vuota.
     */
    public static WorkoutStart refused(String refusalKey) {
        return new WorkoutStart(null, null, false, refusalKey);
    }

    /**
     * The schedule is there and has no exercises: nothing to run. «Esegui» is off on it, but a page
     * opened before it was emptied - or a request by hand - still sent it, and an empty workout
     * became the open one, blocking every other «Esegui» (checks of cut 4a, 26/09).
     */
    public static WorkoutStart emptyPlan() {
        return new WorkoutStart(null, null, true, null);
    }

    public boolean started() {
        return sessionId != null;
    }

    public boolean wasBlocked() {
        return blockedBy != null;
    }
}
