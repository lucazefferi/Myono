package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.BoxAdvice;
import app.hybrx.dto.CoachTones;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.GymCoachReply;
import app.hybrx.dto.NutritionDay;
import app.hybrx.model.CoachTone;
import app.hybrx.model.DashboardBox;
import app.hybrx.repository.DashboardCommentRepository;
import app.hybrx.repository.UserGoalRepository;

/**
 * <b>Il parere del mattino sul cibo si paga una volta</b>, anche con due schede aperte o un ricarico
 * mentre si scrive (verifica del server, B1, 26/09).
 *
 * <p><b>Prima.</b> {@code generate} tornava gratis quello che c'era solo per i riquadri senza bottone: il
 * cibo ha «Come sto andando finora?», e premerlo è chiedere uno sguardo nuovo. Ma la stessa strada la
 * prendeva la richiesta che la pagina manda da sola: due schede su {@code /diet} alle 8, o un ricarico nei
 * 4,2 secondi del ritardo, e partivano due POST, tutte e due pagate - il tetto del riquadro le contava
 * (2 delle 6), non le evitava.
 *
 * <p><b>Ora</b> la richiesta automatica lo dice ({@code auto=true} nell'indirizzo del segnaposto in
 * attesa, che il bottone non ha), e con quel segno anche il riquadro con il bottone guarda se il parere è
 * ancora da scrivere. L'archivio è in memoria: quello che {@code write} mette è quello che la seconda
 * richiesta legge.
 */
class TheMorningAdviceIsPaidOnceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TUESDAY = LocalDate.of(2026, 8, 4);

    private final Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);

    private final DashboardCommentRepository comments = new DashboardCommentRepository(null) {
        @Override
        public Map<DashboardBox, BoxAdvice> advice(UUID userId) {
            return new EnumMap<>(onFile);
        }

        @Override
        public void write(UUID userId, DashboardBox box, LocalDate day, String comment,
                String factsFingerprint, Integer tokensUsed) {
            BoxAdvice before = onFile.get(box);
            int writes = before != null && day.equals(before.day()) ? before.writesToday() + 1 : 1;
            onFile.put(box, new BoxAdvice(comment, Instant.parse("2026-08-04T06:30:00Z"), day, false, writes,
                    factsFingerprint, tokensUsed));
        }
    };

    private final OneShotCoach oneShot = mock(OneShotCoach.class);
    private DashboardCommentService service;

    @BeforeEach
    void setUp() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TUESDAY, LocalTime.of(8, 30)));
        UserService users = mock(UserService.class);
        when(users.getCoachTones(ATHLETE)).thenReturn(new CoachTones(CoachTone.BALANCED, CoachTone.BALANCED));
        when(users.getProfile(ATHLETE)).thenThrow(new IllegalStateException("no profile yet"));
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.fingerprint(ATHLETE)).thenReturn("planned");
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(ATHLETE)).thenReturn(mock(DashboardSummary.class));
        NutritionService nutrition = mock(NutritionService.class, RETURNS_DEEP_STUBS);
        when(nutrition.today(ATHLETE)).thenReturn(new NutritionDay(TUESDAY, List.of(),
                new NutritionDay.Targets(2200, 280, 120, 65, false, false)));
        NextWorkoutService nextWorkout = mock(NextWorkoutService.class);
        when(nextWorkout.forAthlete(any(), any())).thenReturn(new app.hybrx.dto.NextWorkout(List.of(), false, null, false));
        service = new DashboardCommentService(comments, oneShot, dashboard, nutrition,
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS), mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class), mock(UserGoalRepository.class), mock(MemoryService.class),
                clock, users, mock(TrainingHistoryService.class), nextWorkout, planned,
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(mock(app.hybrx.repository.LifestyleRepository.class)));
        when(oneShot.askForAdvice(any(), anyString(), anyString(), anyString(), any()))
                .thenReturn(GymCoachReply.answered("<p>Colazione con le proteine, oggi.</p>"));
    }

    @Test
    @DisplayName("due schede aperte alle 8: la seconda richiesta automatica trova il parere scritto, e non paga")
    void twoTabsPayOnce() {
        service.generate(ATHLETE, DashboardBox.NUTRITION, true);
        GymCoachReply second = service.generate(ATHLETE, DashboardBox.NUTRITION, true);

        assertThat(second.isAnswered()).isTrue();
        verify(oneShot, times(1)).askForAdvice(eq(ATHLETE), eq("box-nutrition"), anyString(), anyString(), any());
        assertThat(onFile.get(DashboardBox.NUTRITION).writesToday()).as("una scritta sola delle sei").isEqualTo(1);
    }

    /**
     * <b>Il parere tiene quanti token è costato scriverlo</b> (04/10, per il debug, V135): tutte le chiamate
     * della scrittura, che qui spende 2.100 token. Il parere già scritto e tornato gratis non li cambia.
     */
    @Test
    @DisplayName("il parere scritto tiene i token della sua scrittura, e uno tornato gratis non li cambia")
    void theAdviceKeepsWhatItCost() {
        AiBudgetGuard counting = new AiBudgetGuard(mock(app.hybrx.repository.AiCallRepository.class),
                new app.hybrx.util.RateLimiter(), new app.hybrx.util.IdGenerator(),
                new AiMetrics(new io.micrometer.core.instrument.simple.SimpleMeterRegistry()), TestClocks.utc(),
                mock(app.hybrx.repository.UserAccountRepository.class), "", 100, 10, 10, 10, 10, 10, 10, 1000, 20, 0, 30);
        when(oneShot.askForAdvice(any(), anyString(), anyString(), anyString(), any())).thenAnswer(call -> {
            counting.recordRounds(null, 1_900, 200);
            return GymCoachReply.answered("<p>Colazione con le proteine, oggi.</p>");
        });
        AiBudgetGuard.startCountingTokens();
        try {
            service.generate(ATHLETE, DashboardBox.NUTRITION, true);
            assertThat(onFile.get(DashboardBox.NUTRITION).tokensUsed()).isEqualTo(2_100);

            service.generate(ATHLETE, DashboardBox.NUTRITION, true);
            assertThat(onFile.get(DashboardBox.NUTRITION).tokensUsed()).isEqualTo(2_100);
        } finally {
            AiBudgetGuard.stopCountingTokens();
        }
    }

    @Test
    @DisplayName("il bottone chiede uno sguardo nuovo: con il parere del mattino già scritto, si paga")
    void theButtonAsksAgain() {
        service.generate(ATHLETE, DashboardBox.NUTRITION, true);
        service.generate(ATHLETE, DashboardBox.NUTRITION, false);

        verify(oneShot, times(2)).askForAdvice(eq(ATHLETE), eq("box-nutrition"), anyString(), anyString(), any());
    }
}
