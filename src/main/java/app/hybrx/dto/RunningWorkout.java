package app.hybrx.dto;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A workout the athlete started and has not finished, as the home page's reminder reads it.
 *
 * <p>Asked for by Davide: <i>"appena io clicco esegui scheda, in home page subito sotto l'anello deve
 * apparire un reminder con scritto scheda in esecuzione, il nome della scheda, un timer che inizia a
 * contare da quanto tempo è in esecuzione, in tempo reale, e il collegamento alla scheda in corso"</i>.
 *
 * <p>Its own record rather than the tracker's {@link WorkoutSessionView}, and the reason is what that
 * one carries: every exercise of the session with every set, eagerly. The home page needs three
 * fields, and reading a whole workout to print a name and a clock would put that cost on every
 * dashboard render. This is filled by a projection query, so the sets are never fetched at all.
 *
 * @param id           the session, so the reminder can link straight back into it
 * @param planName     the schedule being run, which is what the athlete recognises it by
 * @param stillRunning whether this is a workout under way or one left open and forgotten — the
 *     reminder says a different thing for each, because only one of them is true at a time
 */
public record RunningWorkout(UUID id, String planName, Instant startedAt, boolean stillRunning) {

    /**
     * When it started, in epoch milliseconds, for the script that keeps the clock moving.
     *
     * <p>A number rather than a printed time: the only reader is JavaScript, and a script parsing a
     * formatted date breaks the first time somebody changes the format.
     */
    public long startedAtEpochMs() {
        return startedAt.toEpochMilli();
    }

    /**
     * How long it has been running, as {@code h:mm:ss}.
     *
     * <p>Rendered by the server so the reminder reads correctly before any script runs, and stays
     * readable if none ever does. The same subtraction the tracker's counter makes and the same one
     * that becomes the recorded duration at the end — one figure, wherever it is shown.
     *
     * <p>Clamped at zero: the start time is editable, and a clock running backwards is a bug that
     * looks like a haunting.
     */
    public String elapsedLabel() {
        long seconds = Math.max(0L, Duration.between(startedAt, Instant.now()).getSeconds());
        return "%d:%02d:%02d".formatted(seconds / 3600, (seconds % 3600) / 60, seconds % 60);
    }
}
