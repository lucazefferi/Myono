package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import app.myono.TestJson;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.repository.PlannedSessionRepository;
import tools.jackson.databind.ObjectMapper;

/**
 * «Annulla» sotto quello che il coach ha fatto in chat (08/12, Luca: <i>«dev essere tutto reversibile e annullabile
 * sempre»</i>): rimette com'era solo se è ancora come il gesto l'ha lasciata, tutto o niente, e mai su un giorno passato.
 * E una modifica è «chiesta» - fatta subito - solo se le parole citate stanno nel messaggio scritto di questo turno.
 */
class ACoachChangeIsUndoneTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Martedì 8 dicembre. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final ObjectMapper JSON = TestJson.mapper();

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions,
            mock(ActivityRepository.class), mock(TrainingPlanService.class), clock,
            mock(DashboardService.class), mock(MemoryService.class));

    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final ChatRepository conversations = mock(ChatRepository.class);
    private final CoachUndo undo = new CoachUndo(messages, conversations, planned,
            mock(WeekRearrangementService.class), clock, JSON);

    private final ChatConversation conversation = new ChatConversation(UUID.randomUUID(), ATHLETE, "spostami la corsa");

    private PlannedSession aRunOn(LocalDate day) {
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, day, null, null, null, null, null);
        when(sessions.findByIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.of(run));
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        return run;
    }

    /** Il messaggio «Fatto» con il suo inverso, nella conversazione dell'atleta. */
    private ChatMessage done(String inverse) {
        ChatMessage message = new ChatMessage(UUID.randomUUID(), conversation.getId(), ATHLETE, ChatMessage.Role.ASSISTANT,
                "Fatto.");
        message.recordWhatWasDone(null, inverse);
        when(conversations.lockByIdAndUserId(conversation.getId(), ATHLETE)).thenReturn(Optional.of(conversation));
        when(messages.findByIdAndUserId(message.getId(), ATHLETE)).thenReturn(Optional.of(message));
        return message;
    }

    @Test
    @DisplayName("una seduta spostata dal coach torna sul suo giorno, con i suoi segni, e il bottone se ne va")
    void aMovedSessionGoesBack() {
        PlannedSession run = aRunOn(TODAY.plusDays(1));
        PlannedSession.Before before = run.before();
        planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(2));
        ChatMessage message = done(CoachUndo.sessionBack(JSON, before, TODAY.plusDays(2), PlannedStatus.PLANNED));

        assertThat(undo.undo(ATHLETE, conversation.getId(), message.getId())).isEqualTo(CoachUndo.Outcome.UNDONE);

        assertThat(run.getPlannedOn()).isEqualTo(TODAY.plusDays(1));
        assertThat(run.isMoved()).as("com'era: mai spostata").isFalse();
        assertThat(message.undo()).as("annullato una volta: il bottone sparisce").isNull();
        assertThat(message.undoneAt()).isNotNull();
        assertThat(undo.undo(ATHLETE, conversation.getId(), message.getId()))
                .as("il secondo tocco non trova niente").isEqualTo(CoachUndo.Outcome.NOTHING);
    }

    @Test
    @DisplayName("una seduta tolta dal coach torna da fare")
    void aCancelledSessionComesBack() {
        PlannedSession run = aRunOn(TODAY.plusDays(1));
        PlannedSession.Before before = run.before();
        run.skip();
        ChatMessage message = done(CoachUndo.sessionBack(JSON, before, TODAY.plusDays(1), PlannedStatus.SKIPPED));

        assertThat(undo.undo(ATHLETE, conversation.getId(), message.getId())).isEqualTo(CoachUndo.Outcome.UNDONE);
        assertThat(run.getStatus()).isEqualTo(PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("spostata di nuovo a mano dopo: non si tocca, e si dice che è cambiata")
    void aSessionTouchedAfterIsLeftAlone() {
        PlannedSession run = aRunOn(TODAY.plusDays(1));
        PlannedSession.Before before = run.before();
        planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(2));
        ChatMessage message = done(CoachUndo.sessionBack(JSON, before, TODAY.plusDays(2), PlannedStatus.PLANNED));
        planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(4));

        assertThatThrownBy(() -> undo.undo(ATHLETE, conversation.getId(), message.getId()))
                .isInstanceOfSatisfying(CoachUndo.NotUndone.class,
                        refused -> assertThat(refused.outcome()).isEqualTo(CoachUndo.Outcome.CHANGED));
        assertThat(run.getPlannedOn()).isEqualTo(TODAY.plusDays(4));
        assertThat(message.undoneAt()).isNull();
    }

    @Test
    @DisplayName("rimetterla aperta su un giorno ormai passato no: sarebbe una seduta mancata che non ha mai saltato")
    void notBackOntoAPastDay() {
        PlannedSession run = aRunOn(TODAY.minusDays(1));
        PlannedSession.Before before = run.before();
        run.moveTo(TODAY.plusDays(1));

        assertThat(planned.putBack(ATHLETE, before, TODAY.plusDays(1), PlannedStatus.PLANNED))
                .isEqualTo(PlannedSessionService.UNDO_PAST);
        assertThat(run.getPlannedOn()).isEqualTo(TODAY.plusDays(1));
    }

    @Test
    @DisplayName("una seduta aggiunta dal coach se ne va; spostata dopo, resta")
    void anAddedSessionIsTakenBack() {
        PlannedSession run = aRunOn(TODAY.plusDays(3));
        ChatMessage message = done(CoachUndo.sessionAdded(JSON, run.getId(), TODAY.plusDays(3)));

        assertThat(undo.undo(ATHLETE, conversation.getId(), message.getId())).isEqualTo(CoachUndo.Outcome.UNDONE);
        verify(sessions).delete(run);

        PlannedSession moved = aRunOn(TODAY.plusDays(5));
        assertThat(planned.removeAdded(ATHLETE, moved.getId(), TODAY.plusDays(3)))
                .isEqualTo(PlannedSessionService.UNDO_CHANGED);
        verify(sessions, never()).delete(moved);
    }

    @Test
    @DisplayName("un pacchetto si annulla tutto o niente: una parte cambiata ferma tutto, con il motivo")
    void aBundleIsAllOrNothing() {
        PlannedSession first = aRunOn(TODAY.plusDays(1));
        PlannedSession.Before firstBefore = first.before();
        first.moveTo(TODAY.plusDays(2));
        PlannedSession second = aRunOn(TODAY.plusDays(3));
        PlannedSession.Before secondBefore = second.before();
        second.skip();
        second.reopen();
        ChatMessage message = done(CoachUndo.together(JSON, List.of(
                CoachUndo.sessionBack(JSON, firstBefore, TODAY.plusDays(2), PlannedStatus.PLANNED),
                CoachUndo.sessionBack(JSON, secondBefore, TODAY.plusDays(3), PlannedStatus.SKIPPED))));

        assertThatThrownBy(() -> undo.undo(ATHLETE, conversation.getId(), message.getId()))
                .isInstanceOf(CoachUndo.NotUndone.class);
        assertThat(message.undoneAt()).as("la transazione torna indietro: il messaggio non dice annullato").isNull();
    }

    @Test
    @DisplayName("un messaggio di un'altra conversazione non si annulla da questa")
    void onlyFromItsConversation() {
        PlannedSession run = aRunOn(TODAY.plusDays(1));
        ChatMessage message = done(CoachUndo.sessionAdded(JSON, run.getId(), TODAY.plusDays(1)));
        ChatConversation other = new ChatConversation(UUID.randomUUID(), ATHLETE, "un'altra");
        when(conversations.lockByIdAndUserId(other.getId(), ATHLETE)).thenReturn(Optional.of(other));

        assertThat(undo.undo(ATHLETE, other.getId(), message.getId())).isEqualTo(CoachUndo.Outcome.NOTHING);
        verify(sessions, never()).delete(any(PlannedSession.class));
    }

    @Test
    @DisplayName("«chiesta» vuol dire le sue parole nel messaggio scritto: non una parafrasi, non a voce")
    void askedIsTheirWordsTyped() {
        String typed = "Spostami la corsa di domani a giovedì";

        assertThat(CoachOperations.asked("spostami la corsa di domani", context(typed, false))).isTrue();
        assertThat(CoachOperations.asked(null, context(typed, false))).as("proposta dal coach").isFalse();
        assertThat(CoachOperations.asked("sposta la corsa", context(typed, false))).as("parafrasi").isFalse();
        assertThat(CoachOperations.asked("spostami la corsa di domani", context(typed, true))).as("a voce").isFalse();
        assertThat(CoachOperations.asked("corsa di", context(typed, false))).as("senza un verbo che chiede").isFalse();
        assertThat(CoachOperations.asked("spostami", context(typed, false))).as("una parola sola").isFalse();
        assertThat(CoachOperations.asked("spostare la corsa di giovedì",
                context("Non spostare la corsa di giovedì, dimmi solo come va", false))).as("negata").isFalse();
        assertThat(CoachOperations.asked("move my run to Thursday",
                context("Please don't move my run to Thursday", false))).as("negata, in inglese").isFalse();
        assertThat(CoachOperations.asked("aggiungi una corsa", context("Aggiungi una corsa sabato, grazie", false)))
                .isTrue();
    }

    private static ToolContext context(String message, boolean spoken) {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put(CoachTools.USER_MESSAGE_KEY, message);
        if (spoken) {
            values.put(CoachTools.SPOKEN_KEY, true);
        }
        return new ToolContext(values);
    }
}
