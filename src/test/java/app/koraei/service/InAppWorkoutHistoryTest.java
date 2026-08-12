package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.koraei.dto.AthleteProfile;
import app.koraei.model.Accent;
import app.koraei.model.Background;
import app.koraei.model.Activity;
import app.koraei.model.Lifestyle;
import app.koraei.model.Sex;
import app.koraei.model.SportType;
import app.koraei.model.SupportedLanguage;
import app.koraei.model.Theme;
import app.koraei.model.WorkoutSession;
import app.koraei.repository.ActivityRepository;
import app.koraei.util.IdGenerator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * A workout done in the application has to reach the same history as one done on a watch.
 *
 * <p>The defect this covers was not a lost row: sessions were stored correctly the whole time. It
 * was that nothing on the dashboard read that table, so pressing "Termina Allenamento" looked
 * exactly like losing the workout — the recent list, the weekly volume and the calories all carried
 * on as if it had never happened.
 *
 * <p>Two properties matter beyond "a row is written". The write must be idempotent, because a
 * finish can be retried or double-submitted and a duplicated workout inflates every figure built on
 * the table. And it must not invent a training load: TRIMP needs a heart rate this workout does not
 * have, and a made-up value would land in the acute:chronic ratio, which is the one number on the
 * dashboard an athlete is told to act on.
 */
class InAppWorkoutHistoryTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    private ActivityRepository activities;
    private UserService users;
    private InAppWorkoutHistory history;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        users = mock(UserService.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        when(users.getProfile(athlete)).thenReturn(profileWeighing("80"));

        history = new InAppWorkoutHistory(activities, users, new WorkoutEnergyEstimate(), ids,
                mock(org.springframework.context.ApplicationEventPublisher.class));
    }

    private static AthleteProfile profileWeighing(String weightKg) {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                weightKg == null ? null : new BigDecimal(weightKg), new BigDecimal("180"),
                null, SupportedLanguage.ENGLISH, Theme.DARK, Accent.PINK, Background.FULL,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, false);
    }

    private WorkoutSession finishedSession() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, planId, "Push Day");
        session.finish();
        return session;
    }

    @Test
    @DisplayName("finishing a workout puts it in the activity history, named and with its sport")
    void recordsTheWorkout() {
        WorkoutSession session = finishedSession();

        history.record(athlete, session);

        ArgumentCaptor<Activity> saved = ArgumentCaptor.forClass(Activity.class);
        verify(activities).save(saved.capture());
        Activity activity = saved.getValue();

        assertThat(activity.getUserId()).isEqualTo(athlete);
        assertThat(activity.getSource()).isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(activity.getSportType()).isEqualTo(SportType.STRENGTH.id());
        // The schedule's name, because "Strength training" four times in a week says nothing.
        assertThat(activity.getTitle()).isEqualTo("Push Day");
        // The session's id, which is what the unique index deduplicates on and what the history
        // links back through.
        assertThat(activity.getExternalId()).isEqualTo(session.getId().toString());
        assertThat(activity.getStartTime()).isEqualTo(session.getStartedAt());
    }

    @Test
    @DisplayName("no heart rate, no training load - the ratio is not fed a guess")
    void inventsNoTrainingLoad() {
        history.record(athlete, finishedSession());

        ArgumentCaptor<Activity> saved = ArgumentCaptor.forClass(Activity.class);
        verify(activities).save(saved.capture());

        assertThat(saved.getValue().getTrainingLoad()).isNull();
        assertThat(saved.getValue().getAvgHr()).isNull();
    }

    @Test
    @DisplayName("finishing twice records one workout, not two")
    void isIdempotent() {
        WorkoutSession session = finishedSession();
        when(activities.existsByUserIdAndSourceAndExternalId(
                athlete, Activity.SOURCE_IN_APP, session.getId().toString())).thenReturn(true);

        history.record(athlete, session);

        verify(activities, never()).save(any());
    }

    @Test
    @DisplayName("a workout still in progress is not history yet")
    void ignoresAnUnfinishedSession() {
        history.record(athlete, new WorkoutSession(UUID.randomUUID(), athlete, planId, "Push Day"));

        verify(activities, never()).save(any());
    }

    /**
     * The athlete has not entered a weight, so there is no body mass to put in the equation. The
     * workout is still recorded — it happened — with no calorie figure attached.
     */
    @Test
    @DisplayName("no weight on the profile means no calories, not a made-up number")
    void recordsTheWorkoutWithoutInventingCalories() {
        when(users.getProfile(athlete)).thenReturn(profileWeighing(null));

        history.record(athlete, finishedSession());

        ArgumentCaptor<Activity> saved = ArgumentCaptor.forClass(Activity.class);
        verify(activities).save(saved.capture());
        assertThat(saved.getValue().getCalories()).isNull();
    }

    /**
     * The row goes with the session.
     *
     * <p>The lookup is stubbed now because the removal is announced as well as done, and the event has
     * to carry the id of the workout that went — a listener needs to know whether it was the one it had
     * recorded a planned session against. Nothing is removed and nothing is announced when there is no
     * companion, which is the case for a session that never finished; that pair is pinned in
     * {@code DeletedWorkoutTest}, along with the reason this stopped being silent.
     */
    @Test
    @DisplayName("deleting the workout takes its history row with it")
    void forgetsTheCompanionRow() {
        UUID sessionId = UUID.randomUUID();
        Activity companion = new Activity(
                UUID.randomUUID(), athlete, java.time.Instant.now(), SportType.STRENGTH.id());
        when(activities.findByUserIdAndSourceAndExternalId(
                athlete, Activity.SOURCE_IN_APP, sessionId.toString()))
                .thenReturn(java.util.Optional.of(companion));

        history.forget(athlete, sessionId);

        verify(activities).deleteByUserIdAndSourceAndExternalId(
                athlete, Activity.SOURCE_IN_APP, sessionId.toString());
    }
}
