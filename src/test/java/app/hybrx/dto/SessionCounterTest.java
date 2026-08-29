package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The counter at the top of a workout in progress.
 *
 * <p>Asked for by Davide: <i>"quando si fa esegui una scheda di allenamento deve mostrare la scheda
 * in esecuzione e un timer che parte da zero e conta"</i>.
 *
 * <p>The decision worth pinning is which clock it reads. It is not a stopwatch of its own: it is the
 * subtraction that becomes the recorded duration when the workout ends, shown early. A separate
 * stopwatch would sooner or later disagree with the recap — the athlete would watch one figure for an
 * hour and be handed another at the end — and there is no version of that the athlete should have to
 * arbitrate.
 */
class SessionCounterTest {

    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    private static WorkoutSessionView workout(Instant startedAt, Instant finishedAt) {
        return new WorkoutSessionView(UUID.randomUUID(), UUID.randomUUID(), "Push Day",
                startedAt, finishedAt, null, null, false, List.of());
    }

    @Test
    @DisplayName("it starts at zero and counts in hours, minutes and seconds")
    void itCountsFromTheStart() {
        Instant start = Instant.now();

        assertThat(workout(start, start).elapsedLabel()).isEqualTo("0:00:00");
        assertThat(workout(start, start.plusSeconds(62)).elapsedLabel()).isEqualTo("0:01:02");
        assertThat(workout(start, start.plusSeconds(3725)).elapsedLabel()).isEqualTo("1:02:05");
    }

    /**
     * The same subtraction the recap prints, so the figure that ticked upwards all session is the
     * figure that is stored.
     */
    @Test
    @DisplayName("what it counts up to is the duration that gets recorded")
    void theCounterAndTheRecapAgree() {
        Instant start = Instant.now().minusSeconds(3 * 3600);
        WorkoutSessionView done = workout(start, start.plusSeconds(3725));

        assertThat(done.elapsedLabel()).startsWith("1:02");
        assertThat(done.minutes()).isEqualTo(62);
    }

    /**
     * The start time is editable — an athlete writing up Friday's session on Sunday corrects it — and
     * a finger slip can put it in the future. A counter running backwards is a bug that looks like a
     * haunting.
     */
    @Test
    @DisplayName("a start time in the future reads zero, never a negative clock")
    void itNeverRunsBackwards() {
        Instant later = Instant.now().plusSeconds(600);

        assertThat(workout(later, null).elapsedLabel()).isEqualTo("0:00:00");
    }

    /**
     * A finished workout's figure is a fact about the training. Left ticking it would be a measure of
     * how long the page stayed open, which is not a training figure at all — so the attribute the
     * script counts on is absent once the session is over.
     */
    @Test
    @DisplayName("the clock stops when the workout does")
    void aFinishedWorkoutDoesNotTick() throws IOException {
        String tracker = Files.readString(TRACKER, StandardCharsets.UTF_8);

        assertThat(tracker)
                .as("the running flag is set only while the workout is unfinished")
                .contains("data-session-running=${workout.isFinished()} ? null : 'yes'");
        assertThat(Files.readString(SCRIPT, StandardCharsets.UTF_8))
                .as("and the script counts only boxes carrying it")
                .contains(".session-counter[data-session-running]");
    }

    /**
     * The server prints a readable figure and the script replaces it every second. Without that
     * order the counter is empty until the first tick, and empty for good wherever the script never
     * runs.
     */
    @Test
    @DisplayName("the figure is rendered by the server before any script runs")
    void itReadsCorrectlyWithoutTheScript() throws IOException {
        assertThat(Files.readString(TRACKER, StandardCharsets.UTF_8))
                .contains("th:text=\"${workout.elapsedLabel()}\"")
                .as("and it says which schedule is being run, which is the other half of the ask")
                .contains("class=\"session-counter-plan\" th:text=\"${workout.planName()}\"");
    }
}
