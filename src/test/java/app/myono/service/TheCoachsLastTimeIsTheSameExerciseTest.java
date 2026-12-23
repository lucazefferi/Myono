package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import app.myono.dto.ExerciseLoadPoint;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.WorkoutSessionRepository;

/**
 * <b>«L'ultima volta» che il coach confronta con oggi è dello stesso esercizio</b> (05/10). Si legge per voce della
 * scheda, e dopo «Sostituisci» la voce della panca inclinata aveva alle spalle la piana: il coach avrebbe letto «l'ultima
 * volta 80 kg» sotto la prima inclinata da 60, e commentato un calo che non c'è. Per lui è la prima volta, ed è vero.
 */
class TheCoachsLastTimeIsTheSameExerciseTest {

    private static final String FLAT = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String INCLINE = "Barbell_Incline_Bench_Press_-_Medium_Grip";

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID line = UUID.randomUUID();
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);

    private GymCoachService coach() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ZoneOffset.UTC);
        return new GymCoachService(mock(OneShotCoach.class), new GymCoachPrompt(), mock(UserService.class),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), clock,
                new AthleteNotes(mock(MemoryService.class)), sessions, mock(EatingFigures.class), org.mockito.Mockito.mock(WeightLogService.class, ignored -> app.myono.dto.WeightTrend.none()));
    }

    private WorkoutExerciseLog today() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, planId, "Spinta");
        ReflectionTestUtils.setField(session, "startedAt", Instant.parse("2026-10-05T17:00:00Z"));
        WorkoutExerciseLog incline = session.addExercise(UUID.randomUUID(), line, "Panca inclinata con bilanciere");
        incline.linkToCatalog(INCLINE);
        incline.addSet(UUID.randomUUID(), "8", new BigDecimal("60"), (short) 90).toggle();
        return incline;
    }

    private static ExerciseLoadPoint point(UUID line, String catalogId, String name, String day, String kg) {
        return new ExerciseLoadPoint(line, catalogId, name, null, Instant.parse(day + "T17:00:00Z"), new BigDecimal(kg));
    }

    @Test
    @DisplayName("la panca piana di prima sulla stessa voce non è l'ultima volta dell'inclinata")
    void theExerciseBeforeOnTheLineIsNotTheLastTime() {
        when(sessions.loadTrendOfPlan(eq(athlete), eq(planId), any())).thenReturn(List.of(
                point(line, FLAT, "Panca piana con bilanciere", "2026-09-28", "80")));

        assertThat(coach().sessionContext(today().getSession())).contains("FIRST TIME").doesNotContain("80 kg");
    }

    @Test
    @DisplayName("l'inclinata della volta prima sì, anche se la piana è più recente")
    void theSameExerciseIsTheLastTime() {
        when(sessions.loadTrendOfPlan(eq(athlete), eq(planId), any())).thenReturn(List.of(
                point(line, FLAT, "Panca piana con bilanciere", "2026-10-01", "80"),
                point(line, INCLINE, "Panca inclinata con bilanciere", "2026-09-21", "57.5")));

        assertThat(coach().sessionContext(today().getSession()))
                .contains("LAST TIME on this exercise (21/09): heaviest 57.5 kg")
                .doesNotContain("80 kg");
    }
}
