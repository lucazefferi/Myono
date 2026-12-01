package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.BoxAdvice;
import app.myono.dto.DashboardSummary;
import app.myono.dto.GymCoachReply;
import app.myono.dto.NutritionDay;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * <b>Una giornata intera sta nella parte automatica</b> (01/12, DECISIONI 2026-12-01 (14)): Davide vuole che un atleta che si
 * allena ogni giorno, fa il check-up e sincronizza il telefono non arrivi mai al tetto del 25%. Qui le due regole della Home
 * che lo fanno, sul servizio vero con il registro in memoria:
 *
 * <ul>
 *   <li><b>il cibo non si scrive da solo</b> - <i>«Alimentazione deve essere a zero»</i> - in nessuno stato del parere salvato
 *       (fino al 01/12 il primo giro dopo le 04:00 lo chiedeva: la regola che questa prova confrontava fra la Home e
 *       {@code /diet});</li>
 *   <li><b>il commento in testa aspetta il check-up</b> al mattino, e prima del primo allenamento si scrive al più due
 *       volte (<i>«Così ce ne abbiamo massimo 2 al mattino»</i>); un allenamento di oggi lo scrive anche senza check-up, e
 *       da lì il tetto non c'è più.</li>
 * </ul>
 */
class AFullDayFitsTheAutomaticShareTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 27);
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(8, 30));

    @Test
    @DisplayName("il parere del cibo non è mai fra quelli che la Home chiede, qualunque cosa ci sia salvato")
    void theFoodIsNeverAsked() {
        int most = DashboardBox.NUTRITION.maxWritesPerDay();
        Map<String, BoxAdvice> states = new LinkedHashMap<>();
        states.put("niente scritto", null);
        states.put("quello di ieri", advice(TODAY.minusDays(1), false, 1, "p00000000-ieri"));
        states.put("quello di oggi", advice(TODAY, false, 1, "p00000000-oggi"));
        states.put("oggi, segnato da rifare, con l'allenamento cambiato", advice(TODAY, true, 1, "p00000000-prima"));
        states.put("ieri, con le scritture di ieri finite", advice(TODAY.minusDays(1), false, most, "p00000000-ieri"));
        for (Map.Entry<String, BoxAdvice> state : states.entrySet()) {
            Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);
            if (state.getValue() != null) {
                onFile.put(DashboardBox.NUTRITION, state.getValue());
            }
            DashboardCommentService service = service(onFile, mock(OneShotCoach.class));
            assertThat(service.needingAdvice(ATHLETE, mock(DashboardSummary.class)))
                    .as(state.getKey()).doesNotContain(DashboardBox.NUTRITION);
        }
        assertThat(DashboardBox.NUTRITION.writesUnprompted()).isFalse();
        assertThat(AiBudgetGuard.isUnprompted("nutrition-asked")).as("il bottone paga come una domanda").isFalse();
    }

    @Test
    @DisplayName("prima del check-up il commento in testa non si chiede e non si scrive; dopo, sì")
    void theHeadlineWaitsForTheCheckUp() {
        OneShotCoach coach = mock(OneShotCoach.class);
        Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);
        onFile.put(DashboardBox.LOAD, advice(TODAY.minusDays(1), false, 3, "ieri"));
        DashboardCommentService service = service(onFile, coach);
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        service.setCheckIns(checkIns);
        DashboardSummary rest = summary(false);

        assertThat(service.needingAdvice(ATHLETE, rest)).doesNotContain(DashboardBox.LOAD);
        assertThat(service.awaitsTheCheckUp(ATHLETE, rest, null)).isTrue();
        GymCoachReply reply = service.generate(ATHLETE, DashboardBox.LOAD, true);
        assertThat(DashboardCommentService.isWaitingForTheCheckUp(reply)).isTrue();
        verify(coach, never()).askForAdvice(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());

        when(checkIns.today(ATHLETE)).thenReturn(Optional.of(mock(app.myono.dto.DailyCheckInView.class)));
        assertThat(service.needingAdvice(ATHLETE, rest)).contains(DashboardBox.LOAD);
        assertThat(service.awaitsTheCheckUp(ATHLETE, rest, null)).isFalse();
    }

    @Test
    @DisplayName("un allenamento di oggi fa scrivere il commento anche senza check-up")
    void aWorkoutWritesItWithoutTheCheckUp() {
        Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);
        onFile.put(DashboardBox.LOAD, advice(TODAY.minusDays(1), false, 3, "ieri"));
        DashboardCommentService service = service(onFile, mock(OneShotCoach.class));
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        service.setCheckIns(checkIns);

        assertThat(service.awaitsTheCheckUp(ATHLETE, summary(true), null)).isFalse();
        assertThat(service.needingAdvice(ATHLETE, summary(true))).contains(DashboardBox.LOAD);
    }

    @Test
    @DisplayName("al mattino il commento in testa si scrive al più due volte; dalle 13 e dopo un allenamento non c'è tetto")
    void twoInTheMorning() {
        java.time.LocalTime nine = java.time.LocalTime.of(9, 0);
        assertThat(DashboardCommentService.writesPerDay(DashboardBox.LOAD, false, nine)).isEqualTo(2);
        assertThat(DashboardCommentService.writesPerDay(DashboardBox.LOAD, true, nine)).isEqualTo(DashboardBox.LOAD.maxWritesPerDay());
        assertThat(DashboardCommentService.writesPerDay(DashboardBox.LAST_SESSION, false, nine)).isEqualTo(DashboardBox.LAST_SESSION.maxWritesPerDay());
        // Dalle 13 i momenti del pomeriggio e della sera (01/12, DECISIONI (23)): il tetto del mattino li fermava.
        assertThat(DashboardCommentService.writesPerDay(DashboardBox.LOAD, false, java.time.LocalTime.of(13, 0)))
                .isEqualTo(DashboardBox.LOAD.maxWritesPerDay());

        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.today(ATHLETE)).thenReturn(Optional.of(mock(app.myono.dto.DailyCheckInView.class)));
        Map<DashboardBox, BoxAdvice> written = new EnumMap<>(DashboardBox.class);
        written.put(DashboardBox.LOAD, advice(TODAY, false, 2, "prima del sonno"));
        DashboardCommentService morning = service(written, mock(OneShotCoach.class));
        morning.setCheckIns(checkIns);
        assertThat(morning.needingAdvice(ATHLETE, summary(false))).as("due scritte, i fatti cambiati: basta così")
                .doesNotContain(DashboardBox.LOAD);
        // Un allenamento arrivato segna il consiglio da riscrivere (BoxAdviceFreshness): si riscrive, oltre il tetto.
        written.put(DashboardBox.LOAD, advice(TODAY, true, 2, "prima del sonno"));
        assertThat(morning.needingAdvice(ATHLETE, summary(true))).as("arrivato l'allenamento: si riscrive")
                .contains(DashboardBox.LOAD);
    }

    /** Un riepilogo con oggi vuoto o con un allenamento, e un'impronta che non è quella di nessuna riga salvata. */
    private static DashboardSummary summary(boolean trainedToday) {
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.factsFingerprint()).thenReturn("adesso");
        when(summary.checkUpMark()).thenReturn("");
        when(summary.lastSevenDays()).thenReturn(List.of(new DashboardSummary.DayPoint(TODAY, 0,
                trainedToday ? List.of(new DashboardSummary.DayEntry("running", "5 km", 0, 300)) : List.of())));
        return summary;
    }

    private static BoxAdvice advice(LocalDate day, boolean stale, int writes, String facts) {
        return new BoxAdvice("<p>Parere.</p>", Instant.parse("2026-09-26T06:30:00Z"), day, stale, writes, facts);
    }

    private static DashboardCommentService service(Map<DashboardBox, BoxAdvice> onFile, OneShotCoach coach) {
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
        DashboardSummary rest = summary(false);
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(ATHLETE)).thenReturn(rest);
        return new DashboardCommentService(comments, coach, dashboard,
                nutritionService, mock(DailyEnergyService.class, RETURNS_DEEP_STUBS), mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class), mock(UserGoalRepository.class), mock(MemoryService.class),
                clock, users, mock(TrainingHistoryService.class), nextWorkout, planned,
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new DaysOff(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }
}
