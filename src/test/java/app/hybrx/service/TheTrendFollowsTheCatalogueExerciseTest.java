package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.dto.ExerciseLoadPoint;
import app.hybrx.dto.LoadTrendView;
import app.hybrx.model.CatalogLinkedBy;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Il trend di una voce collegata al catalogo segue l'esercizio</b> (05/10, lotto 6): le sedute della panca da ogni
 * scheda, più quelle della stessa voce di prima del collegamento; una voce libera tiene le sue. Le query le prova
 * {@code AnExerciseKeepsItsHistoryAcrossCardsIT}; qui a chi va ogni punto, e che due righe della stessa seduta sono un
 * punto.
 */
class TheTrendFollowsTheCatalogueExerciseTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final WorkoutSessionService service = new WorkoutSessionService(sessions, plans, mock(IdGenerator.class),
            mock(GymCoachService.class), mock(InAppWorkoutHistory.class), TestClocks.utc(),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), new LoadProgression(),
            mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
            mock(ApplicationEventPublisher.class), NO_CATALOG);

    /** La scheda come la passa chi chiama: già letta, con l'atleta dentro la query. */
    private static app.hybrx.dto.TrainingPlanView viewOf(TrainingPlan plan) {
        return new app.hybrx.dto.TrainingPlanView(plan.getId(), plan.getName(), null, plan.getExercises().stream()
                .map(line -> new app.hybrx.dto.PlanExerciseView(line.getId(), line.getName(), null, List.of(),
                        line.getCatalogId()))
                .toList(), 0);
    }

    private static ExerciseLoadPoint point(String catalogId, UUID line, String day, String kg) {
        return new ExerciseLoadPoint(catalogId, line, Instant.parse(day + "T17:00:00Z"), new BigDecimal(kg));
    }

    @Test
    @DisplayName("la panca collegata prende le sedute da ogni scheda e quelle di prima; la voce libera le sue")
    void eachLineGetsItsExercise() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        bench.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        TrainingPlanExercise mine = plan.addExercise(UUID.randomUUID(), "Il mio circuito", null);
        UUID otherCardLine = UUID.randomUUID();
        when(sessions.loadTrendOfExercises(eq(ATHLETE), eq(plan.getId()), any(), any())).thenReturn(List.of(
                point(BENCH, otherCardLine, "2026-09-20", "75"),
                point(BENCH, bench.getId(), "2026-09-10", "70"),
                point(BENCH, otherCardLine, "2026-09-10", "72"),
                point(null, bench.getId(), "2026-09-01", "60"),
                point(null, mine.getId(), "2026-09-01", "20"),
                point(null, mine.getId(), "2026-09-08", "25"),
                point("Barbell_Squat", otherCardLine, "2026-09-15", "100")));

        Map<UUID, LoadTrendView> trends = service.loadTrendsOfPlan(ATHLETE, viewOf(plan));

        assertThat(trends.get(bench.getId()).newestFirst()).extracting(moment -> moment.kg().toPlainString())
                .as("tre sedute: il 10/09 due righe sono un punto, il più alto; lo squat no")
                .containsExactly("75", "72", "60");
        assertThat(trends.get(mine.getId()).newestFirst()).extracting(moment -> moment.kg().toPlainString())
                .containsExactly("25", "20");
        verify(sessions).loadTrendOfExercises(eq(ATHLETE), eq(plan.getId()), eq(List.of(BENCH)), any());
        // La scheda la passa chi chiama, già letta con l'atleta: rileggerla era una query in più (scan, 05/10).
        org.mockito.Mockito.verify(plans, org.mockito.Mockito.never()).findByIdAndUserId(any(), any());
    }

    /**
     * Una seduta libera con soli nomi liberi non ha niente da chiedere: la query, senza scheda e senza esercizi del
     * catalogo, scorreva tutta la storia dell'atleta a ogni spunta (scan del ramo, 05/10).
     */
    @Test
    @DisplayName("una seduta libera senza esercizi del catalogo non legge niente")
    void aFreeSessionReadsNothing() {
        app.hybrx.model.WorkoutSession free = new app.hybrx.model.WorkoutSession(UUID.randomUUID(), ATHLETE, null,
                "Libera");
        free.addExercise(UUID.randomUUID(), null, "Il mio circuito");
        when(sessions.findByIdAndUserId(free.getId(), ATHLETE)).thenReturn(Optional.of(free));

        assertThat(service.loadTrends(ATHLETE, free.getId())).isEmpty();
        org.mockito.Mockito.verify(sessions, org.mockito.Mockito.never())
                .loadTrendOfExercises(any(), any(), any(), any());
    }

    /**
     * Una voce che l'atleta ha scollegato («nessuno di questi») tiene le sedute della sua voce, anche quelle di quando era
     * collegata: come il foglio del trend, che le legge per voce. Trovato dallo scan del ramo (05/10): il segno sulla
     * carta le perdeva, e il foglio no.
     */
    @Test
    @DisplayName("una voce scollegata tiene le sue sedute, anche quelle di quando era collegata")
    void anUnlinkedLineKeepsItsSessions() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Bench press", null);
        bench.unlinkedByTheAthlete();
        when(sessions.loadTrendOfExercises(eq(ATHLETE), eq(plan.getId()), any(), any())).thenReturn(List.of(
                point(BENCH, bench.getId(), "2026-09-10", "70"),
                point(null, bench.getId(), "2026-09-17", "72"),
                point(BENCH, UUID.randomUUID(), "2026-09-20", "90")));

        Map<UUID, LoadTrendView> trends = service.loadTrendsOfPlan(ATHLETE, viewOf(plan));

        assertThat(trends.get(bench.getId()).newestFirst()).extracting(moment -> moment.kg().toPlainString())
                .as("le sue due sedute; la panca di un'altra scheda no").containsExactly("72", "70");
    }
}
