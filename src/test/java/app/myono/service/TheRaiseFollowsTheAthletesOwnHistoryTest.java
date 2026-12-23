package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.TrendSet;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Il coach alza il carico come l'atleta l'ha sempre alzato</b> (Luca, 02/11: <i>«il coach consiglia quasi sempre di
 * aumentare il carico e quasi sempre di 2,5, deve guardare gli incrementi passati [...] i manubri devono sempre
 * incrementare di 2kg [...] l'abbiamo fatto apposta il trend, usiamolo anche noi»</i>).
 *
 * <p>Dalla fine di un allenamento vero, con il servizio vero: la storia è dell'esercizio <b>da ogni scheda</b> (il curl
 * con manubri fatto in un'altra scheda conta), l'attrezzo lo dice il nome quando il catalogo non c'è, e l'andamento in
 * calo che legge il coach ({@link ExerciseTrends}) trattiene.
 */
class TheRaiseFollowsTheAthletesOwnHistoryTest {

    private final UUID athlete = UUID.randomUUID();
    private WorkoutSessionRepository sessions;
    private WorkoutSessionService service;
    private TrainingPlan plan;
    private TrainingPlanExercise curl;
    private WorkoutSession today;

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(app.myono.dto.GymCoachReply.unavailable("gym.coach.unavailable"));
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.recent(any())).thenReturn(Optional.empty());
        service = new WorkoutSessionService(sessions, plans, ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions, new LoadProgression(),
                mock(SelfReportNotes.class), checkIns, mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, mock(GymPain.class),
                mock(GymCandidates.class));

        plan = new TrainingPlan(UUID.randomUUID(), athlete, "Braccia");
        curl = plan.addExercise(UUID.randomUUID(), "Curl con manubri", null);
        when(plans.findByIdAndUserId(plan.getId(), athlete)).thenReturn(Optional.of(plan));

        // Oggi il secondo curl a 14 in questa scheda; prima, in un'altra scheda, 14, 12, 12, 10, 10: due chili ogni due
        // sedute. Della scheda di oggi c'e' solo oggi, e da sola non direbbe niente.
        TrainingPlan other = new TrainingPlan(UUID.randomUUID(), athlete, "Tirata");
        TrainingPlanExercise otherCurl = other.addExercise(UUID.randomUUID(), "Curl con manubri", null);
        List<WorkoutSession> newestFirst = new ArrayList<>();
        today = run(plan, curl, "14");
        newestFirst.add(today);
        for (String kg : List.of("14", "12", "12", "10", "10")) {
            newestFirst.add(run(other, otherCurl, kg));
        }
        when(sessions.findByIdAndUserId(today.getId(), athlete)).thenReturn(Optional.of(today));
        when(sessions.finishedWithExercises(eq(athlete), any(), any(), any())).thenReturn(newestFirst);
    }

    @Test
    @DisplayName("curl con manubri: la storia da ogni scheda, e il passo e' di due chili")
    void theStepIsTwoKilosFromEveryPlan() {
        service.finish(athlete, today.getId());

        assertThat(curl.getCoachRaiseStepKg())
                .as("due sedute chiuse a 14, il suo ritmo e' ogni due: si sale, di 2 e non di 2,5")
                .isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("con l'andamento in calo che legge il coach non si sale")
    void aFallingTrendHoldsTheRaise() {
        // Il carico piu' alto sceso da 14 a 12 nelle ultime sedute: in calo, per le regole di ExerciseTrends.
        Instant now = Instant.parse("2026-11-02T18:00:00Z");
        when(sessions.trendOfExercises(eq(athlete), any(), any(), any())).thenReturn(List.of(
                set(now, "12"), set(now.minusSeconds(86_400 * 3), "14")));

        service.finish(athlete, today.getId());

        assertThat(curl.getCoachRaiseStepKg()).isNull();
    }

    private static TrendSet set(Instant when, String kg) {
        return new TrendSet(UUID.randomUUID(), when, UUID.randomUUID(), null, "Curl con manubri", null, null,
                new BigDecimal(kg), "10", true, null, null);
    }

    /** Una seduta di una scheda con il curl, tre serie da 10 tutte spuntate. */
    private WorkoutSession run(TrainingPlan of, TrainingPlanExercise line, String kg) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, of.getId(), of.getName());
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), line.getId(), line.getName());
        for (int i = 0; i < 3; i++) {
            exercise.addSet(UUID.randomUUID(), "10", new BigDecimal(kg), (short) 60).toggle();
        }
        return session;
    }
}
