package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.BoxAdvice;
import app.hybrx.model.DashboardBox;
import app.hybrx.repository.DashboardCommentRepository;
import app.hybrx.repository.UserGoalRepository;

/**
 * <b>«Alimentazione» chiede una cosa sola: se il parere del cibo è da scrivere</b> (taglio 6, 26/09).
 *
 * <p>Il monitor è passato dalla home a {@code /diet}, e con lui il parere del mattino: si scrive la prima
 * volta che si apre la pagina dopo le 04:00. La home lo sapeva da {@code needingAdvice}, che per
 * rispondere legge il riepilogo dell'allenamento, le sedute programmate, le note e gli infortuni - le
 * impronte di cinque riquadri. Per il cibo non servono: il riquadro ha un'occasione sola, il giorno di
 * alimentazione che gira ({@code BoxAdvice.needsRewriting}, «not for a box about one day of eating»), e
 * un tetto di scritture al giorno. Quindi {@code nutritionAdviceDue} guarda la riga salvata e l'orologio, e
 * la pagina del cibo non paga le letture della home.
 */
class TheFoodPageAsksOnlyForItsAdviceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 3);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    private final DashboardCommentRepository comments = mock(DashboardCommentRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final MemoryService memory = mock(MemoryService.class);
    private final HistoryAndRecordsService injuries = mock(HistoryAndRecordsService.class);
    private final OneShotCoach model = mock(OneShotCoach.class);
    private DashboardCommentService service;

    @BeforeEach
    void setUp() {
        service = new DashboardCommentService(comments, model, dashboard, mock(NutritionService.class),
                mock(DailyEnergyService.class), mock(TrainingPlanService.class), mock(WorkoutSessionService.class),
                mock(UserGoalRepository.class), memory, clock, mock(UserService.class),
                mock(TrainingHistoryService.class), mock(NextWorkoutService.class), planned,
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(injuries),
                new CoachTopicPolicy(), mock(ActivityQueryService.class));
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TUESDAY, LocalTime.of(8, 30)));
    }

    @Test
    @DisplayName("mai scritto: da scrivere")
    void neverWritten() {
        when(comments.advice(ATHLETE)).thenReturn(Map.of());

        assertThat(service.nutritionAdviceDue(ATHLETE)).isTrue();
    }

    @Test
    @DisplayName("scritto ieri, girato il giorno alle 04:00: da scrivere")
    void theDayTurned() {
        onFile(new BoxAdvice("Ieri sera.", Instant.now(), MONDAY, false, 1, "eve"));

        assertThat(service.nutritionAdviceDue(ATHLETE)).isTrue();
    }

    @Test
    @DisplayName("scritto stamattina: niente, anche se l'impronta della home sarebbe cambiata")
    void writtenThisMorning() {
        onFile(new BoxAdvice("Stamattina.", Instant.now(), TUESDAY, false, 1, "am"));

        assertThat(service.nutritionAdviceDue(ATHLETE)).isFalse();
    }

    @Test
    @DisplayName("segnato da riscrivere ma con le scritture del giorno finite: niente")
    void theDaysWritesAreSpent() {
        onFile(new BoxAdvice("Stamattina.", Instant.now(), TUESDAY, true,
                DashboardBox.NUTRITION.maxWritesPerDay(), "am"));

        assertThat(service.nutritionAdviceDue(ATHLETE)).isFalse();
    }

    @Test
    @DisplayName("per rispondere non legge niente di quello che legge la home, e non chiama il modello")
    void itReadsNothingElse() {
        onFile(new BoxAdvice("Ieri sera.", Instant.now(), MONDAY, false, 1, "eve"));

        service.nutritionAdviceDue(ATHLETE);

        verify(dashboard, never()).summaryFor(any());
        verify(planned, never()).fingerprint(any());
        verifyNoInteractions(memory, injuries, model);
    }

    private void onFile(BoxAdvice advice) {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.NUTRITION, advice);
        when(comments.advice(ATHLETE)).thenReturn(stored);
    }
}
