package app.myono.service;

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

import app.myono.dto.AthleteNow;
import app.myono.dto.BoxAdvice;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * <b>«Alimentazione» chiede una cosa sola: se il parere del cibo è da scrivere</b> (taglio 6, 26/09).
 *
 * <p>Il monitor è passato dalla home a {@code /diet}, e con lui il parere del mattino: si scrive la prima
 * volta che si apre la pagina dopo le 04:00. La home lo sapeva da {@code needingAdvice}, che per
 * rispondere legge il riepilogo dell'allenamento, le sedute programmate, le note e gli infortuni - le
 * impronte di cinque riquadri. Per il cibo non servono: il riquadro ha un'occasione sola, il giorno di
 * alimentazione che gira ({@code BoxAdvice.needsRewriting}, «not for a box about one day of eating»), e
 * un tetto di scritture al giorno. Quindi {@code nutritionAdviceDue} guarda la riga salvata e l'istante
 * della pagina, e la pagina del cibo non paga le letture della home.
 *
 * <p><b>L'istante è quello della pagina</b> (verifica del server, M2, 26/09): il metodo leggeva l'orologio
 * per conto suo, e alle 03:59:59 «Oggi mangi» e il sì/no del parere potevano stare su due giorni diversi.
 * Qui l'orologio finto risponde un altro giorno: se il metodo lo leggesse, le prove lo vedrebbero.
 *
 * <p><b>E il confine delle 04:00 si prova</b> (verifica delle prove, V1): con l'orologio fermo alle 08:30
 * il giorno del calendario al posto di quello di alimentazione restava verde, e in produzione fra
 * mezzanotte e le 04:00 il parere di ieri sarebbe stato «da scrivere» a ogni apertura, fino a sei
 * chiamate pagate a notte. Un caso alle 03:00, uno alle 04:30. Gli istanti delle righe sono fissi: un
 * orologio vero accanto a uno finto è la bomba a tempo di {@code src/test/CLAUDE.md}.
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
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(injuries, org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)),
                new CoachTopicPolicy(), mock(ActivityQueryService.class), new LifestyleHours(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
        // Un altro giorno: il metodo deve usare l'istante che la pagina gli passa, non questo.
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ROME, TUESDAY.plusDays(2), LocalTime.of(12, 0)));
    }

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Martedì alle 8:30: la pagina aperta la mattina. */
    private static final AthleteNow MORNING = at(8, 30);
    private static final Instant WRITTEN = Instant.parse("2026-08-03T18:00:00Z");

    private static AthleteNow at(int hour, int minute) {
        return new AthleteNow(ROME, TUESDAY, LocalTime.of(hour, minute));
    }

    @Test
    @DisplayName("mai scritto: da scrivere")
    void neverWritten() {
        when(comments.advice(ATHLETE)).thenReturn(Map.of());

        assertThat(service.nutritionAdviceDue(ATHLETE, MORNING)).isTrue();
    }

    @Test
    @DisplayName("scritto ieri, girato il giorno alle 04:00: da scrivere")
    void theDayTurned() {
        onFile(new BoxAdvice("Ieri sera.", WRITTEN, MONDAY, false, 1, "eve"));

        assertThat(service.nutritionAdviceDue(ATHLETE, MORNING)).isTrue();
    }

    @Test
    @DisplayName("scritto stamattina: niente, anche se l'impronta della home sarebbe cambiata")
    void writtenThisMorning() {
        onFile(new BoxAdvice("Stamattina.", WRITTEN, TUESDAY, false, 1, "am"));

        assertThat(service.nutritionAdviceDue(ATHLETE, MORNING)).isFalse();
    }

    @Test
    @DisplayName("segnato da riscrivere ma con le scritture del giorno finite: niente")
    void theDaysWritesAreSpent() {
        onFile(new BoxAdvice("Stamattina.", WRITTEN, TUESDAY, true,
                DashboardBox.NUTRITION.maxWritesPerDay(), "am"));

        assertThat(service.nutritionAdviceDue(ATHLETE, MORNING)).isFalse();
    }

    @Test
    @DisplayName("per rispondere non legge niente di quello che legge la home, e non chiama il modello")
    void itReadsNothingElse() {
        onFile(new BoxAdvice("Ieri sera.", WRITTEN, MONDAY, false, 1, "eve"));

        service.nutritionAdviceDue(ATHLETE, MORNING);

        verify(dashboard, never()).summaryFor(any());
        verify(planned, never()).fingerprint(any());
        verifyNoInteractions(memory, injuries, model);
    }

    @Test
    @DisplayName("il confine è alle 04:00: alle 03:00 di martedì il parere di lunedì è ancora quello di oggi, alle 04:30 no")
    void theDayOfEatingTurnsAtFour() {
        onFile(new BoxAdvice("Lunedì mattina.", WRITTEN, MONDAY, false, 1, "am"));

        assertThat(service.nutritionAdviceDue(ATHLETE, at(3, 0)))
                .as("alle 03:00 il giorno di alimentazione è ancora lunedì: niente da scrivere, niente da pagare")
                .isFalse();
        assertThat(service.nutritionAdviceDue(ATHLETE, at(4, 30))).as("alle 04:30 è martedì").isTrue();
    }

    @Test
    @DisplayName("segnato da riscrivere lo stesso giorno, con le scritture rimaste: da scrivere")
    void markedStaleWithWritesLeft() {
        onFile(new BoxAdvice("Stamattina.", WRITTEN, TUESDAY, true, 1, "am"));

        assertThat(service.nutritionAdviceDue(ATHLETE, MORNING)).isTrue();
    }

    @Test
    @DisplayName("non legge l'orologio: l'istante è quello della pagina, lo stesso di «Oggi mangi»")
    void itTakesThePagesMoment() {
        onFile(new BoxAdvice("Ieri sera.", WRITTEN, MONDAY, false, 1, "eve"));

        service.nutritionAdviceDue(ATHLETE, MORNING);

        verifyNoInteractions(clock);
    }

    private void onFile(BoxAdvice advice) {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.NUTRITION, advice);
        when(comments.advice(ATHLETE)).thenReturn(stored);
    }
}
