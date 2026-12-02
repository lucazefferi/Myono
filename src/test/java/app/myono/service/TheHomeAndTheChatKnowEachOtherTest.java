package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.BoxAdvice;
import app.myono.dto.AthleteNow;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * La home e la chat sanno cosa dice l'altra (Davide, 22/11: <i>«Ogni funzione deve avere contezza e conoscenza di quello
 * che ha letto e che dice e che consiglia nelle altre sezioni»</i>). Fino ad allora i riquadri della home si leggevano fra
 * loro, ma la chat non sapeva niente di loro, e loro niente della chat: «Myono dice» poteva consigliare un giorno leggero
 * e la chat, un'ora dopo, le ripetute.
 */
class TheHomeAndTheChatKnowEachOtherTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(18, 0));

    @Test
    @DisplayName("la chat riceve i riquadri della home scritti oggi, e non quelli di ieri")
    void theChatReadsTodaysCards() {
        Map<DashboardBox, BoxAdvice> advice = new EnumMap<>(DashboardBox.class);
        advice.put(DashboardBox.LOAD, new BoxAdvice("<p>Oggi lento: le gambe sono ancora piene della soglia.</p>",
                Instant.now(), TODAY, false, 1, "x"));
        advice.put(DashboardBox.LAST_SESSION, new BoxAdvice("<p>Fai la scheda B.</p>", Instant.now(), TODAY.minusDays(1), false, 1, "x"));

        StringBuilder text = new StringBuilder();
        HomeAndChat.homeForTheChat(text, advice, TODAY);

        assertThat(text.toString())
                .contains("WHAT THEIR HOME PAGE SAYS TODAY")
                .contains("Do not contradict them without saying why")
                .contains("Oggi lento: le gambe sono ancora piene della soglia.")
                .as("un riquadro di ieri non e' quello che l'atleta ha davanti")
                .doesNotContain("Fai la scheda B.");

        StringBuilder none = new StringBuilder();
        HomeAndChat.homeForTheChat(none, Map.of(), TODAY);
        assertThat(none.toString()).as("niente scritto oggi, niente blocco").isEmpty();
    }

    @Test
    @DisplayName("un riquadro lungo arriva alla chat tagliato alla fine di una frase, non a metà parola")
    void aLongCardIsCutAtASentence() {
        String sentence = "Questa e' una frase che dice qualcosa di preciso sull'atleta. ";
        String cut = HomeAndChat.cut(sentence.repeat(30), HomeAndChat.HOME_CHARS_FOR_THE_CHAT);

        assertThat(cut.length()).isLessThanOrEqualTo(HomeAndChat.HOME_CHARS_FOR_THE_CHAT + 2);
        assertThat(cut).endsWith("sull'atleta. …");
    }

    /** Revisione del 22/11: tagliata fra i due caratteri di un'emoji, al fornitore arrivava mezza. */
    @Test
    @DisplayName("un taglio che cade dentro a un'emoji la lascia fuori intera, non a metà")
    void aCutDoesNotSplitAnEmoji() {
        String text = "a".repeat(9) + "\uD83C\uDFC3" + "b".repeat(20);

        String cut = HomeAndChat.cut(text, 10);

        assertThat(cut).isEqualTo("a".repeat(9) + " …");
        assertThat(cut.chars().noneMatch(c -> Character.isSurrogate((char) c))).isTrue();
    }

    @Test
    @DisplayName("ogni riquadro della home riceve l'ultima risposta della chat di oggi, chiesta dall'inizio del suo giorno")
    void everyCardReadsTheChat() {
        ChatHistoryService chats = mock(ChatHistoryService.class);
        Instant midnight = TODAY.atStartOfDay(NOW.zone()).toInstant();
        when(chats.latestFromTheCoach(ATHLETE, midnight)).thenReturn(Optional.of(
                "#### La prossima uscita\n- **Ritmo facile:** domani 40 minuti a 6:00, niente ripetute."));

        DashboardCommentService service = service(chats);
        for (DashboardBox box : DashboardBox.values()) {
            // La valutazione dell'ultimo allenamento senza un allenamento non ha niente da valutare, e si ferma lì (02/12): la
            // chat con un allenamento la prova TheWorkoutIsAssessedOnItsOwnTest.
            if (box == DashboardBox.LAST_SESSION) {
                continue;
            }
            String prompt = service.contextFor(ATHLETE, NOW, box);
            assertThat(prompt).as(box.name()).contains("WHAT YOU TOLD THEM IN THE CHAT TODAY");
            String block = prompt.substring(prompt.indexOf("WHAT YOU TOLD THEM IN THE CHAT TODAY"));
            block = block.substring(0, block.indexOf("\"\n", block.indexOf('"') + 1));
            assertThat(block).as(box.name())
                    .contains("Ritmo facile: domani 40 minuti a 6:00, niente ripetute.")
                    .as("senza i segni del Markdown, che nel prompt sono rumore")
                    .doesNotContain("####").doesNotContain("**");
        }

        ChatHistoryService silent = mock(ChatHistoryService.class);
        when(silent.latestFromTheCoach(eq(ATHLETE), any())).thenReturn(Optional.empty());
        assertThat(service(silent).contextFor(ATHLETE, NOW, DashboardBox.LOAD))
                .as("oggi la chat non ha parlato: nessun blocco")
                .doesNotContain("WHAT YOU TOLD THEM IN THE CHAT TODAY");
    }

    private static DashboardCommentService service(ChatHistoryService chats) {
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(any())).thenReturn(mock(app.myono.dto.DashboardSummary.class));
        return new DashboardCommentService(mock(DashboardCommentRepository.class),
                mock(OneShotCoach.class), dashboard,
                mock(NutritionService.class, RETURNS_DEEP_STUBS), mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS), mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class, RETURNS_DEEP_STUBS),
                mock(AthleteClock.class, RETURNS_DEEP_STUBS), mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS), mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS), mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.myono.repository.PainReportRepository.class)),
                new CoachTopicPolicy(), mock(ActivityQueryService.class),
                new DaysOff(new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))),
                mock(ScheduledSessions.class), chats);
    }
}
