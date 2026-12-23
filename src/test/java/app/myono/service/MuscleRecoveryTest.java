package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.RecoveryFigure;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.model.WorkoutSession;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * How recovered each group is (22/12, Luca: «gli ultimi allenati sono colorati in base a quanto e dove ha caricato l'allenamento e
 * gradualmente col recupero il colore torna verso il grigio», then «Muscolo grande 48 ore, piccolo 36»).
 */
class MuscleRecoveryTest {

    private static final Instant NOW = Instant.parse("2026-12-22T18:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private static final UUID ATHLETE = UUID.randomUUID();

    private static MuscleRecovery.Done done(int hoursAgo, Map<Muscle, Double> sets) {
        return new MuscleRecovery.Done(sets, NOW.minus(Duration.ofHours(hoursAgo)));
    }

    private static RecoveryFigure figure(Set<Muscle> sore, MuscleRecovery.Done... done) {
        return MuscleRecovery.figure(false, List.of(done), sore, List.of(), NOW);
    }

    private static double share(RecoveryFigure figure, Muscle muscle) {
        return figure.loads().stream().filter(load -> load.muscle() == muscle).mapToDouble(RecoveryFigure.Load::share)
                .findFirst().orElse(0);
    }

    @Test
    @DisplayName("un gruppo grande si spegne in 48 ore, uno piccolo in 36, in linea retta dalla fine dell'allenamento")
    void bigInFortyEightSmallInThirtySix() {
        Map<Muscle, Double> full = Map.of(Muscle.QUADRICEPS, 10.0, Muscle.CALVES, 10.0);

        assertThat(share(figure(Set.of(), done(0, full)), Muscle.QUADRICEPS)).isEqualTo(1);
        assertThat(share(figure(Set.of(), done(24, full)), Muscle.QUADRICEPS)).isCloseTo(.5, within(.001));
        assertThat(share(figure(Set.of(), done(18, full)), Muscle.CALVES)).isCloseTo(.5, within(.001));
        RecoveryFigure later = figure(Set.of(), done(36, full));
        assertThat(share(later, Muscle.CALVES)).as("36 ore: il polpaccio è pronto").isZero();
        assertThat(share(later, Muscle.QUADRICEPS)).as("il quadricipite no").isCloseTo(.25, within(.001));
        assertThat(figure(Set.of(), done(48, full)).loads()).isEmpty();
    }

    @Test
    @DisplayName("due allenamenti vicini si sommano, fino al colore pieno")
    void twoWorkoutsAddUp() {
        RecoveryFigure two = figure(Set.of(), done(24, Map.of(Muscle.GLUTES, 4.0)), done(0, Map.of(Muscle.GLUTES, 3.0)));
        assertThat(share(two, Muscle.GLUTES)).isCloseTo(.5, within(.001));

        RecoveryFigure much = figure(Set.of(), done(1, Map.of(Muscle.CHEST, 9.0)), done(0, Map.of(Muscle.CHEST, 9.0)));
        assertThat(share(much, Muscle.CHEST)).isEqualTo(1);
    }

    @Test
    @DisplayName("è pronto quando si spegne l'ultimo carico, non il primo")
    void readyWhenTheLastLoadRunsOut() {
        RecoveryFigure two = figure(Set.of(), done(30, Map.of(Muscle.LATS, 8.0)), done(2, Map.of(Muscle.LATS, 3.0)));
        assertThat(two.loads()).extracting(RecoveryFigure.Load::ready).containsExactly(NOW.plus(Duration.ofHours(46)));
    }

    @Test
    @DisplayName("l'ora di «pronti» sale alla mezz'ora: 6:47 prometterebbe una precisione che non c'è")
    void readyIsSaidToTheHalfHour() {
        assertThat(MuscleRecovery.onTheHalfHour(Instant.parse("2026-12-24T06:47:12Z"))).isEqualTo("2026-12-24T07:00:00Z");
        assertThat(MuscleRecovery.onTheHalfHour(Instant.parse("2026-12-24T06:30:00Z"))).isEqualTo("2026-12-24T06:30:00Z");
    }

    @Test
    @DisplayName("i DOMS di oggi tengono acceso il gruppo anche senza ore da smaltire, e non dicono un'ora")
    void theDomsKeepAGroupLit() {
        RecoveryFigure sore = figure(Set.of(Muscle.HAMSTRINGS), done(1, Map.of(Muscle.TRICEPS, 2.0)));

        assertThat(sore.loads()).extracting(RecoveryFigure.Load::muscle).containsExactly(Muscle.HAMSTRINGS, Muscle.TRICEPS);
        RecoveryFigure.Load hamstrings = sore.loads().get(0);
        assertThat(hamstrings.share()).isEqualTo(MuscleRecovery.SORE);
        assertThat(hamstrings.doms()).isTrue();
        assertThat(hamstrings.ready()).isNull();
        assertThat(share(figure(Set.of(Muscle.CHEST), done(0, Map.of(Muscle.CHEST, 10.0))), Muscle.CHEST))
                .as("un carico più forte dei DOMS resta quello che è").isEqualTo(1);
    }

    @Test
    @DisplayName("sotto un ventesimo del pieno il gruppo è recuperato, e il più carico viene prima")
    void aTraceIsRecovered() {
        RecoveryFigure figure = figure(Set.of(), done(0, Map.of(Muscle.BICEPS, .4, Muscle.LATS, 3.0, Muscle.CHEST, 6.0)));
        assertThat(figure.loads()).extracting(RecoveryFigure.Load::muscle).containsExactly(Muscle.CHEST, Muscle.LATS);
    }

    @Test
    @DisplayName("senza esercizi le serie si stimano dai minuti: la corsa sulle gambe, il nuoto sopra, la camminata niente")
    void estimatedFromTheMinutes() {
        Map<Muscle, Double> run = MuscleRecovery.estimated(SportType.RUNNING, 60, 0);
        assertThat(run.values().stream().mapToDouble(Double::doubleValue).sum()).as("una serie ogni dieci minuti")
                .isCloseTo(6, within(.001));
        assertThat(run.get(Muscle.CALVES)).isCloseTo(2.1, within(.001));
        assertThat(MuscleRecovery.estimated(SportType.OTHER, 60, 0)).isEqualTo(run);
        assertThat(MuscleRecovery.estimated(SportType.TRAIL, 60, 800).get(Muscle.QUADRICEPS)).isCloseTo(3, within(.001));
        assertThat(MuscleRecovery.estimated(SportType.SWIMMING, 40, 0)).containsOnlyKeys(Muscle.LATS, Muscle.SHOULDERS,
                Muscle.TRICEPS, Muscle.CHEST);
        assertThat(MuscleRecovery.estimated(SportType.WALKING, 90, 0)).isEmpty();
        assertThat(MuscleRecovery.estimated(SportType.STRENGTH, 60, 0)).as("i pesi di un orologio non dicono cosa hanno lavorato")
                .isEmpty();
        assertThat(MuscleRecovery.estimated(SportType.HIKING, 150, 300)).as("una gita in piano").isEmpty();
        assertThat(MuscleRecovery.estimated(SportType.HIKING, 150, 700)).as("una in salita").isNotEmpty();
    }

    // --- from the athlete's own rows

    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final ActivitySourceRepository sources = mock(ActivitySourceRepository.class);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
    private final DailyCheckInService checkIns = mock(DailyCheckInService.class);
    private final OnePageReads page = OnePageReads.of(ATHLETE, mock(WeekAvailabilityService.class), checkIns);
    private final MuscleWork work = mock(MuscleWork.class);
    private final OpenInjuries injuries = mock(OpenInjuries.class);
    private final NamedSports named = mock(NamedSports.class);
    private final MuscleRecovery recovery = new MuscleRecovery(activities, sources, sessions, planned, work, injuries, named);

    private static Activity workout(String sport, int endedHoursAgo, int minutes) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE,
                NOW.minus(Duration.ofHours(endedHoursAgo)).minus(Duration.ofMinutes(minutes)), sport);
        activity.setDurationSeconds(minutes * 60);
        return activity;
    }

    private RecoveryFigure silhouette(boolean female) {
        return recovery.of(ATHLETE, female, TODAY, NOW, List.of(), page);
    }

    private void done(Activity... all) {
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any())).thenReturn(List.of(all));
        when(checkIns.doms(ATHLETE)).thenReturn(List.of());
    }

    @Test
    @DisplayName("una seduta di palestra conta le sue serie, una corsa i suoi minuti, e una dura del piano pesa la metà in più")
    void theRowsOfTheAthlete() {
        Activity gym = workout("STRENGTH", 24, 60);
        Activity run = workout("RUNNING", 0, 40);
        done(gym, run);
        UUID session = UUID.randomUUID();
        WorkoutSession log = mock(WorkoutSession.class);
        when(log.getId()).thenReturn(session);
        when(sources.sessionsBehind(eq(ATHLETE), any(), any())).thenReturn(Map.of(gym.getId(), session));
        when(sessions.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenReturn(List.of(log));
        when(work.sets(log)).thenReturn(Map.of(Muscle.CHEST, 8.0));

        RecoveryFigure figure = silhouette(true);
        assertThat(figure.female()).isTrue();
        assertThat(share(figure, Muscle.CHEST)).as("otto serie, a metà del recupero").isCloseTo(.4, within(.001));
        assertThat(share(figure, Muscle.CALVES)).as("quaranta minuti facili").isCloseTo(.14, within(.001));

        PlannedSession hard = mock(PlannedSession.class);
        when(hard.getHard()).thenReturn(true);
        when(hard.getDoneActivityId()).thenReturn(run.getId());
        when(planned.findByUserIdAndDoneActivityIdIn(eq(ATHLETE), anyCollection())).thenReturn(List.of(hard));
        assertThat(share(silhouette(true), Muscle.CALVES)).as("le ripetute").isCloseTo(.21, within(.001));
    }

    /** The first version asked an empty map for the session of a workout that has none, and the whole home was an error. */
    @Test
    @DisplayName("chi negli ultimi giorni ha solo camminato in montagna, senza una seduta di palestra, ha la sua sagoma")
    void onlyWorkoutsWithoutASession() {
        Activity hike = workout("HIKING", 1, 180);
        hike.setElevationGainMeters(new BigDecimal("900"));
        done(hike);
        assertThat(silhouette(false).loads().get(0).muscle()).isEqualTo(Muscle.QUADRICEPS);
    }

    @Test
    @DisplayName("dolori e infortuni sono quelli che leggono tutti i coach")
    void thePainsEveryCoachReads() {
        done();
        when(injuries.hurting(ATHLETE, TODAY, List.of(), page)).thenReturn(List.of(
                new OpenInjuries.Hurt(app.myono.model.BodyArea.SHOULDER, app.myono.model.BodyArea.Side.RIGHT, 3, false, false),
                new OpenInjuries.Hurt(app.myono.model.BodyArea.ANKLE_FOOT, app.myono.model.BodyArea.Side.LEFT, 0, true, false)));
        assertThat(silhouette(false).sores()).containsExactly(
                new RecoveryFigure.Sore(app.myono.model.BodyArea.SHOULDER, app.myono.model.BodyArea.Side.RIGHT, 3, false, false),
                new RecoveryFigure.Sore(app.myono.model.BodyArea.ANKLE_FOOT, app.myono.model.BodyArea.Side.LEFT, 0, true, false));
    }

    @Test
    @DisplayName("un infortunio della clavicola ha un posto solo sulla sagoma, anche se la sua nota parla di spalla e di collo")
    void theCollarboneIsOnePlace() {
        done();
        app.myono.model.BodyArea.Side right = app.myono.model.BodyArea.Side.RIGHT;
        when(injuries.hurting(ATHLETE, TODAY, List.of(), page)).thenReturn(List.of(
                new OpenInjuries.Hurt(app.myono.model.BodyArea.NECK, right, 0, true, true),
                new OpenInjuries.Hurt(app.myono.model.BodyArea.SHOULDER, right, 0, true, true)));
        assertThat(silhouette(false).sores())
                .containsExactly(new RecoveryFigure.Sore(app.myono.model.BodyArea.SHOULDER, right, 0, true, true));
    }
}
