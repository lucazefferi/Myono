package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.ResourceBundleMessageSource;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.model.ChatConversation;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.repository.ChatRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * <b>Di domenica sera la settimana che comincia domani si riorganizza.</b>
 *
 * <p>Riportato da Luca il 04/10 alle 20:06, con quattro schermate: le ripetute di lunedì 5 da
 * scambiare con il lento di mercoledì 7. Il coach ha risposto «La settimana del 5 ottobre è già
 * chiusa» e poi «Domani, 5 ottobre, non è nella settimana corrente». Gli strumenti accettavano solo i
 * giorni da oggi a questa domenica, e di domenica quei giorni sono uno solo. Adesso la finestra arriva
 * alla domenica della settimana dopo ({@link TrainingWeek#lastDayTheCoachChanges}).
 *
 * <p>Come {@link TheWeekIsRearrangedAsAWholeTest}: da {@link CoachOperations} a
 * {@link WeekRearrangementService} a {@link WeekRearranger} senza mock in mezzo, su entità vere che la
 * conferma modifica davvero.
 */
class TheSundayEveningReachesNextWeekTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID CONVERSATION = UUID.randomUUID();
    /** Domenica 4 ottobre 2026, la sera della segnalazione. */
    private static final LocalDate SUN = LocalDate.of(2026, 10, 4);
    private static final LocalDate MON = SUN.plusDays(1);
    private static final LocalDate TUE = SUN.plusDays(2);
    private static final LocalDate WED = SUN.plusDays(3);
    private static final LocalDate THU = SUN.plusDays(4);

    private final List<PlannedSession> rows = new ArrayList<>();
    private ChatConversation conversation;
    private CoachOperations operations;
    private PlannedSession race;

    private static PlannedSession row(SportType sport, SessionKind kind, LocalDate day, String km,
            String note) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, km == null ? null : new BigDecimal(km), null, null, note);
        session.classify(kind);
        return session;
    }

    private PlannedSession add(PlannedSession session) {
        rows.add(session);
        return session;
    }

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        // Oggi la gara, gia' corsa: e' il «ieri» del lunedi'.
        race = add(row(SportType.RUNNING, SessionKind.RACE, SUN, "10", null));
        race.fulfilledBy(UUID.randomUUID());

        PlannedSessionRepository repository = mock(PlannedSessionRepository.class);
        when(repository.between(eq(ATHLETE), any(), any())).thenAnswer(ask -> {
            LocalDate from = ask.getArgument(1);
            LocalDate to = ask.getArgument(2);
            return rows.stream().filter(r -> !r.getPlannedOn().isBefore(from) && !r.getPlannedOn().isAfter(to))
                    .toList();
        });
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenAnswer(ask -> {
            java.util.Collection<UUID> ids = ask.getArgument(1);
            return rows.stream().filter(r -> ids.contains(r.getId())).toList();
        });
        UserService users = mock(UserService.class);
        when(users.getWeekPreferences(ATHLETE))
                .thenReturn(new UserService.WeekPreferences(true, null));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(SUN);
        WeekRearrangementService rearrangements = new WeekRearrangementService(repository, users,
                clock, mock(PlannedSessionService.class), mock(HeavyLegs.class), mock(MemoryService.class),
                mock(GymPain.class), mock(app.hybrx.repository.AthleteEventRepository.class),
                mock(app.hybrx.repository.DailyCheckInRepository.class),
                mock(app.hybrx.repository.PlannedSessionEaseRepository.class),
                new WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class)));

        ChatRepository conversations = mock(ChatRepository.class);
        conversation = new ChatConversation(CONVERSATION, ATHLETE, "scambia le ripetute");
        when(conversations.lockByIdAndUserId(CONVERSATION, ATHLETE))
                .thenReturn(java.util.Optional.of(conversation));
        when(conversations.findByIdAndUserId(CONVERSATION, ATHLETE))
                .thenReturn(java.util.Optional.of(conversation));
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        operations = new CoachOperations(conversations, new CoachPendingActions(conversations, org.mockito.Mockito.mock(app.hybrx.repository.ChatMessageRepository.class)), users,
                mock(ObjectProvider.class), mock(DietPlanStore.class), mock(PlannedSessionService.class),
                mock(TrainingPlanService.class), mock(ObjectProvider.class),
                app.hybrx.TestJson.mapper(), language, messages, clock, mock(AthleteEventService.class),
                rearrangements, new CoachTopicPolicy(), mock(HistoryAndRecordsService.class),
                mock(MemoryService.class), mock(app.hybrx.repository.PainReportRepository.class),
                mock(WorkoutFromPhoto.class), TheWeekIsRearrangedAsAWholeTest.adapted(rearrangements,
                        new WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class)), messages),
                mock(org.springframework.beans.factory.ObjectProvider.class), mock(WeightLogService.class),
                mock(AthleteResultService.class), mock(org.springframework.beans.factory.ObjectProvider.class));
    }

    private static ToolContext context(String message) {
        return new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, ATHLETE,
                CoachOperations.CONVERSATION_ID_KEY, CONVERSATION,
                CoachTools.USER_MESSAGE_KEY, message));
    }

    @Test
    @DisplayName("le ripetute di domani al posto del lento di mercoledì: una proposta, e si scrive dopo il sì")
    void tomorrowsIntervalsSwapWithWednesday() {
        PlannedSession intervals = add(row(SportType.RUNNING, null, MON, "8",
                "Ripetute · 5×1.000 m @ 4:30 · rec 90\""));
        add(row(SportType.STRENGTH, SessionKind.STRENGTH, TUE, null, null));
        PlannedSession easy = add(row(SportType.RUNNING, SessionKind.EASY_RUN, WED, "6", null));
        add(row(SportType.STRENGTH, SessionKind.STRENGTH, THU, null, null));
        add(row(SportType.RUNNING, SessionKind.LONG_RUN, SUN.plusDays(6), "14", null));

        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(),
                intervals.getId().toString(), WED.toString(),
                context("scambia le ripetute di domani con la corsa facile di mercoledì"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        assertThat(proposed.get("summary").toString())
                .contains("Riorganizzo la settimana che comincia lunedì 5 ottobre 2026")
                .contains("Ripetute 8 km: da lunedì 05/10 a mercoledì 07/10");
        assertThat(intervals.getPlannedOn()).as("niente è scritto prima del sì").isEqualTo(MON);

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied").containsEntry("action", "week_rearranged");
        assertThat(intervals.getPlannedOn()).isEqualTo(WED);
        // Dal 30/10 (F1) il calcolo è quello di «Riorganizza», con «mai due corse di fila»: il lungo è sabato, la gara era
        // domenica, la palestra è martedì e giovedì, e il lento non ha un giorno. Salta, e la proposta lo diceva.
        assertThat(easy.getPlannedOn().equals(WED) && easy.getStatus() == app.hybrx.model.PlannedStatus.PLANNED)
                .as("il lento non resta sotto le ripetute").isFalse();
        assertThat(race.getPlannedOn()).as("la domenica non si tocca").isEqualTo(SUN);
    }

    /**
     * La domenica resta ferma ma conta: le ripetute il giorno dopo la gara sono due giorni duri di
     * fila. Se la settimana dopo si riorganizzasse senza la domenica, lunedì sarebbe il posto più
     * vicino e più libero.
     */
    @Test
    @DisplayName("la gara di domenica conta come vicina: le ripetute non vanno a lunedì")
    void sundaysRaceIsMondaysNeighbour() {
        PlannedSession intervals = add(row(SportType.RUNNING, null, TUE, "8",
                "Ripetute · 5×1.000 m @ 4:30 · rec 90\""));
        add(row(SportType.RUNNING, SessionKind.EASY_RUN, WED, "6", null));

        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(TUE.toString()),
                null, null, context("martedì non posso"));
        assertThat(proposed).containsEntry("status", "confirmation_required");
        operations.confirmPendingChange(context("Sì"));

        assertThat(intervals.getPlannedOn()).isNotEqualTo(TUE).isNotEqualTo(MON);
    }

    /**
     * Una settimana dopo senza posto per le ripetute. Fino al 30/10 la chat le portava al lento della settimana successiva;
     * dal 30/10 (F1, DA-FARE §49) la chat calcola come «Riorganizza», che resta nella sua settimana: le ripetute saltano, la
     * proposta lo dice, e la settimana dopo non si tocca. Con un piano, la seduta chiave che salta apre «Il piano non torna».
     */
    @Test
    @DisplayName("una settimana dopo senza posto: le ripetute saltano e la proposta lo dice, la settimana successiva resta")
    void theIntervalsStayInTheirWeek() {
        PlannedSession intervals = add(row(SportType.RUNNING, null, MON, "8",
                "Ripetute · 5×1.000 m @ 4:30 · rec 90\""));
        PlannedSession easyAfter = add(row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(7), "6", null));
        List<String> wholeWeek = java.util.stream.IntStream.range(0, 7)
                .mapToObj(i -> MON.plusDays(i).toString()).toList();

        Map<String, Object> proposed = operations.proposeWeekRearrangement(wholeWeek, null, null,
                context("la settimana prossima sono via"));
        assertThat(proposed).containsEntry("status", "confirmation_required");
        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied");
        assertThat(proposed.get("summary").toString()).contains("la tolgo");
        assertThat(intervals.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.SKIPPED);
        assertThat(easyAfter.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("giorni di due settimane in una domanda: una settimana alla volta")
    void oneWeekAtATime() {
        PlannedSession intervals = add(row(SportType.RUNNING, null, MON, "8",
                "Ripetute · 5×1.000 m @ 4:30 · rec 90\""));

        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(SUN.toString()),
                intervals.getId().toString(), TUE.toString(), context("oggi e lunedì non riesco"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", WeekRearrangementService.ONE_WEEK_AT_A_TIME);
        assertThat(proposed.get("instead").toString()).contains("this week first");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    @Test
    @DisplayName("oltre la domenica della settimana dopo, no")
    void notBeyondNextSunday() {
        Map<String, Object> proposed = operations.proposeWeekRearrangement(
                List.of(SUN.plusDays(8).toString()), null, null, context("lunedì fra due settimane non posso"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", "day_not_this_week_or_next");
    }
}
