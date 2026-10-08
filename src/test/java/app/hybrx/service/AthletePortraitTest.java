package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.LoadTrendView;
import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.RecordRow;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.DailyCheckIn;
import app.hybrx.model.RecordArea;
import app.hybrx.model.SorenessArea;

/**
 * Il ritratto completo: ogni pezzo compare, e dove non c'e' niente lo dice.
 *
 * <p>Il modello non deve inventare ({@code MODELLO.md} §6): un pezzo mancante che tace e' un invito a
 * immaginarlo. Qui un atleta vuoto ha ogni pezzo con «none»/«nothing», e un atleta pieno li ha con i
 * numeri che Java ha calcolato - il carico piu' pesante, la media del sonno, la zona dolente ricorrente.
 */
class AthletePortraitTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 3);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private final UserService users = mock(UserService.class);
    private final HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final DailyCheckInService checkIns = mock(DailyCheckInService.class);
    private final TrainingPlanService plans = mock(TrainingPlanService.class);
    private final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    private final WeightLogService weights = mock(WeightLogService.class);

    @SuppressWarnings("unchecked")
    private AthletePortrait portrait() {
        when(users.getGoalsForm(ATHLETE)).thenReturn(new GoalsForm());
        when(weights.trendFor(ATHLETE)).thenReturn(app.hybrx.dto.WeightTrend.none());
        ObjectProvider<WorkoutSessionService> byName = mock(ObjectProvider.class);
        when(byName.getObject()).thenReturn(workouts);
        // I sei mesi veri, sulle stesse letture del ritratto: gli infortuni del periodo e i record stanno li' (03/10).
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        SixMonths sixMonths = new SixMonths(mock(TrainingHistoryService.class), mock(PlannedSessionService.class),
                checkIns, weights, history, mock(DashboardService.class), mock(ActivityQueryService.class), clock);
        return new AthletePortrait(users, mock(CoachPrompt.class), new AthleteNotes(mock(MemoryService.class)),
                new OpenInjuries(history, org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), history, events, mock(TrainingHistoryService.class),
                mock(DashboardService.class), weights, mock(HealthSleepService.class),
                mock(HealthStepsService.class), checkIns, plans, byName, mock(ActivityQueryService.class),
                new LifestyleHours(mock(app.hybrx.repository.LifestyleRepository.class)), sixMonths);
    }

    @Test
    @DisplayName("un atleta senza niente: ogni pezzo dice che non c'e', nessuno tace")
    void anEmptyAthleteSaysSo() {
        StringBuilder text = new StringBuilder();
        portrait().appendTo(text, ATHLETE, TODAY, ROME, AthletePortrait.For.GYM_CARD);

        assertThat(text.toString())
                .contains("GOALS: none set.")
                .contains("DATES THEY MARKED").contains("- none")
                .contains("LAST 14 DAYS").contains("- nothing recorded")
                .contains("WEEKLY VOLUME: no training recorded yet.")
                .contains("CHECK-UPS OVER THE LAST 4 WEEKS: none filled in.")
                .contains("RECORDS:").contains("- none yet")
                .contains("- no schedule yet");
    }

    @Test
    @DisplayName("un atleta pieno: il carico piu' pesante e l'ultimo, la media del sonno e la zona dolente, l'infortunio guarito, il record")
    void aFullAthleteHasTheFigures() {
        UUID planId = UUID.randomUUID();
        UUID squat = UUID.randomUUID();
        when(plans.gym(ATHLETE)).thenReturn(List.of(new TrainingPlanView(planId, "Gambe A", null,
                List.of(new PlanExerciseView(squat, "Squat", null, List.of(), null)), 12)));
        when(workouts.loadTrendsOfPlan(eq(ATHLETE), argThat(card -> card.id().equals(planId)))).thenReturn(Map.of(squat,
                new LoadTrendView("Squat", List.of(
                        new LoadTrendView.Session(LocalDateTime.of(2026, 9, 21, 18, 0), new BigDecimal("60.0"), "8", false),
                        new LoadTrendView.Session(LocalDateTime.of(2026, 9, 28, 18, 0), new BigDecimal("62.5"), "8", false),
                        new LoadTrendView.Session(LocalDateTime.of(2026, 10, 1, 18, 0), new BigDecimal("60.0"), "10", false)))));
        when(checkIns.lastDays(eq(ATHLETE), anyInt())).thenReturn(List.of(
                new DailyCheckIn(ATHLETE, TODAY.minusDays(1), 4, 2, 3, 2, 4, SorenessArea.maskOf(Set.of(SorenessArea.LEGS))),
                new DailyCheckIn(ATHLETE, TODAY.minusDays(2), 2, 4, 3, 2, 4, SorenessArea.maskOf(Set.of(SorenessArea.LEGS))),
                new DailyCheckIn(ATHLETE, TODAY.minusDays(3), 3, 3, 1, 2, 4, 0)));
        AthleteInjury calf = mock(AthleteInjury.class);
        when(calf.getName()).thenReturn("polpaccio sinistro");
        when(calf.getStartedOn()).thenReturn(TODAY.minusDays(40));
        when(calf.getResolvedOn()).thenReturn(TODAY.minusDays(12));
        when(history.injuries(ATHLETE, 0)).thenReturn(List.of(calf));
        when(history.records(ATHLETE, ROME)).thenReturn(Map.of(RecordArea.RUN, List.of(
                new RecordRow("10k", "10 km", "42:10", LocalDate.of(2026, 4, 12), "ACTIVITY", null, null, null))));
        when(events.forThePrompt(ATHLETE)).thenReturn(List.of("RACE «Mezza di Milano» - in 49 days"));

        StringBuilder text = new StringBuilder();
        portrait().appendTo(text, ATHLETE, TODAY, ROME, AthletePortrait.For.GYM_CARD);

        assertThat(text.toString())
                .contains("Squat: heaviest 62.5 kg, last 60 kg x 10 on 01/10")
                .contains("3 filled in; average sleep 3.0/5, average fatigue 3.0/5")
                .contains("soreness reported in the legs on 2 of 3 days")
                .contains("INJURIES IN THE PERIOD: polpaccio sinistro from " + TODAY.minusDays(40) + " to " + TODAY.minusDays(12))
                .contains("SIX MONTHS, MONTH BY MONTH")
                .contains("run, 10 km: 42:10 (2026-04-12)")
                .contains("RACE «Mezza di Milano» - in 49 days");
    }

    @Test
    @DisplayName("per la settimana i carichi non servono: il conto della palestra, e niente elenco di sedute")
    void theWeekGetsTheCountNotTheLoads() {
        StringBuilder text = new StringBuilder();
        portrait().appendTo(text, ATHLETE, TODAY, ROME, AthletePortrait.For.WEEK);

        assertThat(text.toString())
                .contains("GYM SESSIONS IN THE LAST 8 WEEKS: 0")
                .doesNotContain("WHAT THEY LIFT ON EACH EXERCISE")
                .doesNotContain("LAST 14 DAYS");
    }
}
