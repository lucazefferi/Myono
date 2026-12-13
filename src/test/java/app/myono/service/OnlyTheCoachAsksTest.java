package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.DashboardBox;
import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * La domanda finale la fa solo il coach sotto l'anello.
 *
 * <p>Il commento del diario alimentare chiudeva con <i>"come sta il dolore alla scapola ora?"</i>.
 * La domanda era giusta — una nota sulla spalla non verificata da mesi va rimessa in discussione —
 * ma nel posto sbagliato: <i>"non ha senso che il monitor nutrizionale mi chieda perché dolore alla
 * spalla, e soprattutto non ha senso considerato che non c'è box di testo per rispondere"</i>.
 *
 * <p>Domandare senza dare modo di rispondere non è interesse, è rumore: l'atleta legge una domanda,
 * non ha dove metterla, e la volta dopo salta la frase intera. La riga per rispondere sta sotto il
 * commento della scheda del carico — una sola in tutta la home — e in chat.
 *
 * <p>Eseguito e non letto: il prompt è testo, e un test che cerca una frase nel sorgente non sa dire
 * a quale scheda quella frase è finita. Questo costruisce le due schede e guarda cosa esce.
 */
class OnlyTheCoachAsksTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private DashboardCommentService service;
    private HistoryAndRecordsService history;

    @BeforeEach
    void setUp() {
        history = mock(HistoryAndRecordsService.class);
        MemoryService memory = mock(MemoryService.class);
        // Una nota vecchia di mesi: e' la condizione che accende la richiesta di chiedere.
        Instant longAgo = Instant.now().minus(200, ChronoUnit.DAYS);
        when(memory.listOpen(any())).thenReturn(List.of(new MemoryEntry(
                UUID.randomUUID(), "Dolore alla scapola destra sotto carico",
                MemorySource.SELF_REPORT, longAgo, longAgo, null)));

        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(any(UUID.class))).thenReturn(LocalDate.of(2026, 9, 11));
        when(clock.zoneOf(any(UUID.class))).thenReturn(ZoneId.from(ZoneOffset.UTC));

        service = new DashboardCommentService(
                mock(DashboardCommentRepository.class), mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS),
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), memory, clock,
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(history, org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new DaysOff(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }

    private String notesFor(DashboardBox box) {
        StringBuilder text = new StringBuilder();
        service.appendNotes(text, ATHLETE, new app.myono.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"), java.time.LocalDate.now(), java.time.LocalTime.NOON), box);
        return text.toString();
    }

    @Test
    @DisplayName("sotto l'anello il coach chiede della nota vecchia")
    void theCoachAsks() {
        assertThat(notesFor(DashboardBox.LOAD))
                .as("e' l'unica scheda con una riga per rispondere")
                .contains("SO ASK");
    }

    @Test
    @DisplayName("il diario alimentare no, e gli viene detto di non farlo")
    void theNutritionCardDoesNot() {
        String nutrition = notesFor(DashboardBox.NUTRITION);

        assertThat(nutrition)
                .as("la nota vecchia c'e' e si legge, come su ogni scheda")
                .contains("scapola");
        assertThat(nutrition)
                .as("ma chiedere qui e' chiedere dove non si puo' rispondere")
                .doesNotContain("SO ASK")
                .contains("DO NOT ASK ABOUT THEM HERE");
    }

    /**
     * A suspected C6 fracture just in, and the box under the ring closed asking about the left shoulder (13/12): with an
     * injury opened in the last two weeks the coach is told not to ask about the old notes at all.
     */
    @Test
    @DisplayName("con un infortunio di pochi giorni nemmeno sotto l'anello si chiede della nota vecchia")
    void notNextToAFreshInjury() {
        when(history.openInjuries(ATHLETE)).thenReturn(List.of(new app.myono.model.AthleteInjury(ATHLETE,
                "Sospetta infrazione C6", LocalDate.now().minusDays(2), null)));

        assertThat(notesFor(DashboardBox.LOAD))
                .contains("scapola")
                .doesNotContain("SO ASK")
                .contains(DashboardCommentService.FRESH_INJURY_NO_ASK);
    }
}
