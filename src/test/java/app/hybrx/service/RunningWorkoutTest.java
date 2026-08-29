package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

import app.hybrx.dto.RunningWorkout;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * The reminder on the home page: a workout that is open right now.
 *
 * <p>Asked for by Davide: <i>"appena io clicco esegui scheda, in home page subito sotto l'anello deve
 * apparire un reminder con scritto scheda in esecuzione, il nome della scheda, un timer che inizia a
 * contare da quanto tempo è in esecuzione, in tempo reale, e il collegamento alla scheda in corso"</i>.
 *
 * <p>The one that would be quietly wrong is the end of it. An unfinished session is not deleted or
 * closed by anything, so an athlete who presses "Esegui" and walks away leaves one behind for ever —
 * and a reminder is only a reminder while what it claims is still true. Past the window it goes
 * quiet, and the session stays exactly where it was.
 */
class RunningWorkoutTest {

    private final UUID athlete = UUID.randomUUID();

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);

    private WorkoutSessionService service() {
        return service(mock(InAppWorkoutHistory.class));
    }

    private WorkoutSessionService service(InAppWorkoutHistory history) {
        return new WorkoutSessionService(sessions,
                mock(app.hybrx.repository.TrainingPlanRepository.class),
                mock(app.hybrx.util.IdGenerator.class), mock(GymCoachService.class),
                history, mock(AthleteClock.class),
                mock(org.springframework.transaction.support.TransactionTemplate.class),
                mock(LoadProgression.class));
    }

    private static WorkoutSession startedAt(Instant when) {
        WorkoutSession session =
                new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Push Day");
        session.moveTo(when);
        return session;
    }

    private void open(WorkoutSession... rows) {
        when(sessions.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(eq(athlete), any()))
                .thenReturn(List.of(rows));
    }

    /** The newest first, because it is the one just pressed. */
    @Test
    @DisplayName("the workout being tracked reaches the page, at the top")
    void theOpenWorkoutReachesThePage() {
        open(startedAt(Instant.now().minusSeconds(600)));

        assertThat(service().openWorkouts(athlete))
                .singleElement()
                .satisfies(running -> {
                    assertThat(running.planName()).isEqualTo("Push Day");
                    assertThat(running.elapsedLabel()).isEqualTo("0:10:00");
                    assertThat(running.stillRunning()).isTrue();
                });
    }

    /**
     * Reported: <i>"se faccio partire più allenamenti insieme vedo solo il primo nella home, invece
     * devo avere la possibilità di vederli tutti"</i>. Nobody trains in two gyms at once — which was
     * the reasoning for showing one — but the data disagrees, and the ones underneath were then
     * unreachable in exactly the way a single open workout used to be.
     */
    @Test
    @DisplayName("several workouts started together are all offered, newest first")
    void everyOpenWorkoutIsOffered() {
        WorkoutSession newest = startedAt(Instant.now().minusSeconds(300));
        WorkoutSession middle = startedAt(Instant.now().minusSeconds(900));
        WorkoutSession oldest = startedAt(Instant.now().minus(Duration.ofHours(30)));
        open(newest, middle, oldest);

        assertThat(service().openWorkouts(athlete))
                .extracting(app.hybrx.dto.RunningWorkout::id)
                .containsExactly(newest.getId(), middle.getId(), oldest.getId());
    }

    /** A reminder that unrolls into a screenful of abandoned schedules is a list, not a reminder. */
    @Test
    @DisplayName("the page asks for a bounded number of them, not every one ever opened")
    void theListIsBounded() {
        open();

        service().openWorkouts(athlete);

        ArgumentCaptor<Pageable> asked = ArgumentCaptor.forClass(Pageable.class);
        verify(sessions).findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(
                eq(athlete), asked.capture());
        assertThat(asked.getValue().getPageSize()).isBetween(2, 10);
    }

    /**
     * The report this was rebuilt for: <i>"mi ritrovo una scheda aperta, non chiusa, e non c'ho modo
     * di richiuderla"</i>.
     *
     * <p>Nothing in the application closes a session on the athlete's behalf, so one left open stays
     * open. A reminder that gave up after a few hours would leave exactly that state — something to
     * close and no route to it — so it stays, and only stops claiming the workout is happening.
     */
    @Test
    @DisplayName("a workout left open yesterday is still offered, and no longer called \"running\"")
    void anAbandonedWorkoutIsStillReachable() {
        open(startedAt(Instant.now().minus(Duration.ofHours(19))));

        assertThat(service().openWorkouts(athlete))
                .as("it must not disappear: it is the only way back to the session to close it")
                .singleElement()
                .satisfies(left -> assertThat(left.stillRunning())
                        .as("but nobody has been training for nineteen hours")
                        .isFalse());
    }

    /** Just inside the window it is still the workout the athlete is standing in. */
    @Test
    @DisplayName("a session from a couple of hours ago is still under way")
    void aRecentSessionIsStillRunning() {
        open(startedAt(Instant.now().minus(Duration.ofHours(2))));

        assertThat(service().openWorkouts(athlete))
                .singleElement()
                .satisfies(running -> assertThat(running.stillRunning()).isTrue());
    }

    @Test
    @DisplayName("nothing open means nothing on the page")
    void nothingOpenMeansNoReminder() {
        open();

        assertThat(service().openWorkouts(athlete)).isEmpty();
    }

    /**
     * The two ways out of a workout, and both have to close it.
     *
     * <p>Reported: <i>"se faccio elimina allenamento prima di averlo terminato dà errore e mantiene
     * scheda aperta e timer in home"</i>. Deleting an unfinished workout used to go looking for the
     * activity row that is written at "Termina Allenamento" — which for a session that never finished
     * does not exist. Nothing is asked for now, so the route out of a workout somebody is stuck in is
     * one delete and nothing else.
     */
    @Test
    @DisplayName("deleting a workout that never finished touches nothing but the workout")
    void deletingAnUnfinishedWorkoutIsJustTheDelete() {
        WorkoutSession open = startedAt(Instant.now().minusSeconds(600));
        when(sessions.findByIdAndUserId(open.getId(), athlete)).thenReturn(java.util.Optional.of(open));
        InAppWorkoutHistory history = mock(InAppWorkoutHistory.class);

        assertThat(service(history).delete(athlete, open.getId())).isTrue();

        verify(sessions).delete(open);
        org.mockito.Mockito.verifyNoInteractions(history);
    }

    /** A finished one does have a companion row in the history, and it goes with it. */
    @Test
    @DisplayName("deleting a finished workout also removes its row from the history")
    void deletingAFinishedWorkoutTidiesUpAfterIt() {
        WorkoutSession done = startedAt(Instant.now().minusSeconds(3600));
        done.finish();
        when(sessions.findByIdAndUserId(done.getId(), athlete)).thenReturn(java.util.Optional.of(done));
        InAppWorkoutHistory history = mock(InAppWorkoutHistory.class);

        assertThat(service(history).delete(athlete, done.getId())).isTrue();

        verify(history).forget(athlete, done.getId());
    }

    /** The reminder's own arithmetic, which is all this record does. */
    @Test
    @DisplayName("it counts up from the start, in hours, minutes and seconds")
    void itCountsFromTheStart() {
        Instant now = Instant.now();

        assertThat(new RunningWorkout(UUID.randomUUID(), "Push Day", now, true).elapsedLabel())
                .isEqualTo("0:00:00");
        assertThat(new RunningWorkout(UUID.randomUUID(), "Push Day", now.minusSeconds(3725), true)
                .elapsedLabel()).isEqualTo("1:02:05");
    }

    /**
     * The start time is editable and a finger slip can put it ahead of now. A clock running backwards
     * is a bug that looks like a haunting.
     */
    @Test
    @DisplayName("a start in the future reads zero, never a negative clock")
    void itNeverRunsBackwards() {
        RunningWorkout ahead =
                new RunningWorkout(UUID.randomUUID(), "Push Day", Instant.now().plusSeconds(600), true);

        assertThat(ahead.elapsedLabel()).isEqualTo("0:00:00");
    }

    @Test
    @DisplayName("the epoch figure the script reads is the start time itself")
    void theScriptIsGivenTheStart() {
        Instant start = Instant.now().minusSeconds(90);

        assertThat(new RunningWorkout(UUID.randomUUID(), "Push Day", start, true).startedAtEpochMs())
                .isEqualTo(start.toEpochMilli());
    }

    /**
     * The reminder is a link into the workout, whole: the reason it exists is to get back in, and a
     * box with a link at the bottom asks the athlete to aim at a word when the box would do.
     */
    @Test
    @DisplayName("the whole reminder is the way back into the workout")
    void theReminderIsTheLink() throws IOException {
        String fragment = Files.readString(
                Path.of("src/main/resources/templates/fragments/running-workout.html"),
                StandardCharsets.UTF_8);

        assertThat(fragment)
                .contains("th:href=\"@{'/sessions/' + ${workout.id()}}\"")
                .as("the name of the schedule being run")
                .contains("${workout.planName()}")
                .as("and a figure the server has already worked out, for before the script runs")
                .contains("${workout.elapsedLabel()}")
                .as("the rest behind a +N that opens without a line of script")
                .contains("'+' + ${runningWorkouts.size() - 1}");
    }

    /** Both counters - the home reminder and the tracker's own - are moved by the same script. */
    @Test
    @DisplayName("every counter on the page is kept moving, not just the first")
    void theScriptMovesAllOfThem() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8))
                .contains("querySelectorAll('.session-counter[data-session-running]')");
    }
}
