package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.BoxAdvice;
import app.myono.dto.DashboardSummary;
import app.myono.dto.NutritionDay;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * <b>La home chiede il parere del cibo con la domanda di {@code /diet}</b> (27/09).
 *
 * <p>Il monitor è tornato sulla home con la carta del coach, e la carta chiede da sola il parere quando è da
 * scrivere. Su {@code /diet} lo decide {@code nutritionAdviceDue}; sulla home {@code needingAdvice}, che decide
 * tutti i riquadri. Due posti per la stessa regola: con l'impronta dei fatti dell'allenamento cambiata nello
 * stesso giorno, la home diceva «non da scrivere» e {@code /diet} «da scrivere». Ora il riquadro del cibo è
 * deciso da un metodo solo, e questa prova confronta le due risposte stato per stato.
 */
class TheHomeAsksTheFoodPagesQuestionTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 27);
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(8, 30));

    @Test
    @DisplayName("per ogni stato del parere del cibo, la home e /diet danno la stessa risposta")
    void theSameAnswer() {
        int most = DashboardBox.NUTRITION.maxWritesPerDay();
        Map<String, BoxAdvice> states = new LinkedHashMap<>();
        states.put("niente scritto", null);
        states.put("quello di ieri", advice(TODAY.minusDays(1), false, 1, "p00000000-ieri"));
        states.put("quello di oggi", advice(TODAY, false, 1, "p00000000-oggi"));
        states.put("oggi, segnato da rifare, con l'allenamento cambiato", advice(TODAY, true, 1, "p00000000-prima"));
        states.put("oggi, da rifare ma senza scritture", advice(TODAY, true, most, "p00000000-prima"));
        states.put("ieri, con le scritture di ieri finite", advice(TODAY.minusDays(1), false, most, "p00000000-ieri"));
        for (Map.Entry<String, BoxAdvice> state : states.entrySet()) {
            DashboardCommentService service = service(state.getValue());
            boolean food = service.nutritionAdviceDue(ATHLETE, NOW);
            boolean home = service.needingAdvice(ATHLETE, mock(DashboardSummary.class)).contains(DashboardBox.NUTRITION);
            assertThat(home).as(state.getKey()).isEqualTo(food);
        }
    }

    private static BoxAdvice advice(LocalDate day, boolean stale, int writes, String facts) {
        return new BoxAdvice("<p>Parere.</p>", Instant.parse("2026-09-26T06:30:00Z"), day, stale, writes, facts);
    }

    private static DashboardCommentService service(BoxAdvice nutrition) {
        Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);
        if (nutrition != null) {
            onFile.put(DashboardBox.NUTRITION, nutrition);
        }
        DashboardCommentRepository comments = new DashboardCommentRepository(null) {
            @Override
            public Map<DashboardBox, BoxAdvice> advice(UUID userId) {
                return new EnumMap<>(onFile);
            }
        };
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(NOW);
        UserService users = mock(UserService.class);
        when(users.getProfile(ATHLETE)).thenThrow(new IllegalStateException("no profile yet"));
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.agenda(ATHLETE)).thenReturn(new app.myono.service.PlannedSessionService.Agenda("planned", java.util.List.of()));
        NutritionService nutritionService = mock(NutritionService.class, RETURNS_DEEP_STUBS);
        when(nutritionService.today(ATHLETE)).thenReturn(new NutritionDay(TODAY, List.of(),
                new NutritionDay.Targets(2200, 280, 120, 65, false, false)));
        NextWorkoutService nextWorkout = mock(NextWorkoutService.class);
        when(nextWorkout.forAthlete(any(), any())).thenReturn(new app.myono.dto.NextWorkout(List.of(), false, null, false));
        return new DashboardCommentService(comments, mock(OneShotCoach.class), mock(DashboardService.class),
                nutritionService, mock(DailyEnergyService.class, RETURNS_DEEP_STUBS), mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class), mock(UserGoalRepository.class), mock(MemoryService.class),
                clock, users, mock(TrainingHistoryService.class), nextWorkout, planned,
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }
}
