package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.ResourceBundleMessageSource;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.model.ChatConversation;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SkipReason;
import app.hybrx.model.SportType;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.repository.ChatRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * La settimana riorganizzata dalla chat: proposta, conferma e ritorno indietro, sulle righe vere.
 *
 * <p>Riportato con tre schermate il 23/09: <i>«Oggi non riuscirò ad andare a correre»</i>, poi
 * <i>«Domani ho già palestra in programma, puoi rimescolare la mia settimana spostando corsa a
 * domani?»</i>, e il coach ha messo le ripetute sopra la palestra. Qui la stessa settimana passa da
 * {@link CoachOperations} a {@link WeekRearrangementService} a {@link WeekRearranger} senza nessun
 * mock in mezzo: solo il repository e il profilo sono finti, e le righe che il repository restituisce
 * sono entità vere che la conferma modifica davvero.
 */
class TheWeekIsRearrangedAsAWholeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final LocalDate MON = LocalDate.of(2026, 9, 21);
    private static final LocalDate WED = MON.plusDays(2);
    private static final LocalDate THU = MON.plusDays(3);

    private PlannedSessionRepository repository;
    private ChatConversation conversation;
    private CoachOperations operations;
    private PlannedSession quality;
    private PlannedSession gymThu;
    private List<PlannedSession> rows;

    private static PlannedSession row(SportType sport, SessionKind kind, LocalDate day, String km,
            String note) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, km == null ? null : new BigDecimal(km), null, null, note);
        session.classify(kind);
        return session;
    }

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        PlannedSession gymTue = row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(1), null, null);
        gymTue.fulfilledBy(UUID.randomUUID());
        quality = row(SportType.RUNNING, null, WED, "8", "Ripetute · 4×1.000 m @ 4:38 · rec 90\"");
        gymThu = row(SportType.STRENGTH, SessionKind.STRENGTH, THU, null, null);
        PlannedSession easyFri = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(4), "6", null);
        PlannedSession gymSat = row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(5), null, null);
        PlannedSession longSun = row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(6), "14", null);
        rows = List.of(gymTue, quality, gymThu, easyFri, gymSat, longSun);

        repository = mock(PlannedSessionRepository.class);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(rows);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenAnswer(ask -> {
            java.util.Collection<UUID> ids = ask.getArgument(1);
            return rows.stream().filter(r -> ids.contains(r.getId())).toList();
        });
        UserService users = mock(UserService.class);
        // Corsa e palestra separate, detto da lui: la regola che il coach non conosceva.
        when(users.getWeekPreferences(ATHLETE))
                .thenReturn(new UserService.WeekPreferences(true, EnumSet.noneOf(java.time.DayOfWeek.class)));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(WED);
        WeekRearrangementService rearrangements = new WeekRearrangementService(repository, users,
                clock, mock(PlannedSessionService.class), mock(HeavyLegs.class), mock(MemoryService.class));

        ChatRepository conversations = mock(ChatRepository.class);
        conversation = new ChatConversation(CONVERSATION, ATHLETE, "oggi non riesco");
        when(conversations.lockByIdAndUserId(CONVERSATION, ATHLETE))
                .thenReturn(java.util.Optional.of(conversation));
        when(conversations.findByIdAndUserId(CONVERSATION, ATHLETE))
                .thenReturn(java.util.Optional.of(conversation));
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        operations = new CoachOperations(conversations, new CoachPendingActions(conversations), users,
                mock(ObjectProvider.class), mock(DietPlanStore.class), mock(PlannedSessionService.class),
                mock(TrainingPlanService.class), mock(ObjectProvider.class), mock(ObjectProvider.class),
                new ObjectMapper(), language, messages, clock, mock(AthleteEventService.class),
                rearrangements, new CoachTopicPolicy(), mock(HistoryAndRecordsService.class),
                mock(MemoryService.class));
    }

    private static ToolContext context(String message) {
        return new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, ATHLETE,
                CoachOperations.CONVERSATION_ID_KEY, CONVERSATION,
                CoachTools.USER_MESSAGE_KEY, message));
    }

    @Test
    @DisplayName("oggi non riesco, la corsa a domani: una proposta sola, e la palestra non resta sotto le ripetute")
    void theWholeWeekIsProposedAndConfirmedOnce() {
        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(WED.toString()),
                quality.getId().toString(), THU.toString(),
                context("oggi non riesco, sposta la corsa a domani"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        String summary = proposed.get("summary").toString();
        assertThat(summary).contains("Riorganizzo il resto della settimana")
                .contains("Ripetute 8 km: da mercoledì a giovedì")
                .contains("corsa e palestra in giorni diversi, come hai scelto");
        assertThat(quality.getPlannedOn()).as("niente è scritto prima del sì").isEqualTo(WED);

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied").containsEntry("action", "week_rearranged");
        assertThat(quality.getPlannedOn()).isEqualTo(THU);
        boolean gymStillThursday = gymThu.getStatus() == PlannedStatus.PLANNED
                && gymThu.getPlannedOn().equals(THU);
        assertThat(gymStillThursday).as("la palestra non resta sotto le ripetute").isFalse();
        if (gymThu.getStatus() == PlannedStatus.SKIPPED) {
            assertThat(gymThu.getSkipReason())
                    .as("saltata per scelta confermata, non un giorno difficile")
                    .isEqualTo(SkipReason.CHOSE_NOT_TO);
        }
        assertThat(conversation.getRearrangementUndo()).as("si può tornare indietro").isNotNull();
    }

    @Test
    @DisplayName("e si torna indietro: tutto com'era, con una conferma sola")
    void itCanBeUndone() {
        LocalDate gymDay = gymThu.getPlannedOn();
        operations.proposeWeekRearrangement(List.of(WED.toString()), quality.getId().toString(),
                THU.toString(), context("sposta la corsa a domani"));
        operations.confirmPendingChange(context("Sì"));

        Map<String, Object> undo = operations.proposeUndoRearrangement(context("rimetti com'era"));
        assertThat(undo).containsEntry("status", "confirmation_required");
        Map<String, Object> restored = operations.confirmPendingChange(context("Sì"));

        assertThat(restored).containsEntry("status", "applied").containsEntry("action", "week_restored");
        assertThat(quality.getPlannedOn()).isEqualTo(WED);
        assertThat(gymThu.getPlannedOn()).isEqualTo(gymDay);
        assertThat(gymThu.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(conversation.getRearrangementUndo()).as("l'inverso si usa una volta").isNull();
    }

    @Test
    @DisplayName("se la settimana è cambiata fra la proposta e il sì, non si scrive niente")
    void aWeekThatChangedMeanwhileIsNotTouched() {
        operations.proposeWeekRearrangement(List.of(WED.toString()), quality.getId().toString(),
                THU.toString(), context("sposta la corsa a domani"));
        // Trascinata a mano nel frattempo.
        gymThu.moveTo(MON.plusDays(6));

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "not_applied");
        assertThat(quality.getPlannedOn()).as("nemmeno le ripetute si muovono").isEqualTo(WED);
    }
}
