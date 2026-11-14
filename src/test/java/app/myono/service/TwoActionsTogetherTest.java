package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;

/**
 * Più azioni insieme, con un sì solo (09/11).
 *
 * <p>Luca, dopo la proposta bloccata: <i>«Deve poter eseguire doppie azioni assieme»</i> - togliere il test di domani e
 * spostare la palestra, chiesti insieme. Fino a oggi la seconda proposta dello stesso giro del modello tornava indietro
 * («pending_proposal_exists»), e il coach doveva chiedere le due cose una alla volta. Ora le proposte dello stesso giro si
 * mettono in un pacchetto, con i riepiloghi numerati e un «Sì» per tutte: il sì le applica tutte o nessuna
 * ({@code CoachOperations.confirmPendingChange}).
 */
class TwoActionsTogetherTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();
    private final ChatRepository conversations = mock(ChatRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final CoachPendingActions pending = new CoachPendingActions(conversations, messages);
    private final Instant turn = Instant.parse("2026-11-09T14:20:00Z");
    private final ChatConversation conversation = new ChatConversation(conversationId, athlete, "Ciao");

    private static final String TEST_OFF = "Togliere il test dei 5 km di domani.";
    private static final String GYM_MOVED = "Spostare la palestra di oggi a domani.";

    /** L'ultima cosa che il coach ha scritto è del giro di prima: le proposte di adesso non sono ancora state dette. */
    private void aNewTurn() {
        ChatMessage before = new ChatMessage(UUID.randomUUID(), conversationId, athlete, ChatMessage.Role.ASSISTANT,
                "Vuoi che tolga il test e sposti la palestra?");
        ReflectionTestUtils.setField(before, "createdAt", turn.minusSeconds(60));
        when(conversations.lockByIdAndUserId(conversationId, athlete)).thenReturn(Optional.of(conversation));
        when(messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(eq(conversationId), eq(athlete), any()))
                .thenReturn(List.of(before));
    }

    @Test
    @DisplayName("due proposte nello stesso giro: un pacchetto, con i due riepiloghi numerati")
    void twoProposalsInOneTurnGoTogether() {
        aNewTurn();

        assertThat(pending.propose(athlete, conversationId, "EVENT_CHANGE", "{\"a\":1}", TEST_OFF, turn).stored()).isTrue();
        CoachPendingActions.Proposed second = pending.propose(athlete, conversationId, "SESSION_CHANGE", "{\"b\":2}",
                GYM_MOVED, turn.plusSeconds(2));

        assertThat(second.stored()).as("la seconda entra, non torna indietro").isTrue();
        assertThat(second.pending().type()).isEqualTo(CoachPendingActions.TOGETHER);
        assertThat(second.pending().summary()).isEqualTo("1. " + TEST_OFF + "\n2. " + GYM_MOVED);
        assertThat(CoachPendingActions.partsOf(second.pending()))
                .extracting(CoachPendingActions.Part::type, CoachPendingActions.Part::payload)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("EVENT_CHANGE", "{\"a\":1}"),
                        org.assertj.core.groups.Tuple.tuple("SESSION_CHANGE", "{\"b\":2}"));
    }

    @Test
    @DisplayName("la stessa proposta chiamata due volte resta una")
    void theSameProposalTwiceIsOne() {
        aNewTurn();

        pending.propose(athlete, conversationId, "EVENT_CHANGE", "{\"a\":1}", TEST_OFF, turn);
        CoachPendingActions.Proposed again = pending.propose(athlete, conversationId, "EVENT_CHANGE", "{\"a\":1}", TEST_OFF,
                turn.plusSeconds(1));

        assertThat(again.pending().type()).isEqualTo("EVENT_CHANGE");
        assertThat(again.pending().summary()).isEqualTo(TEST_OFF);
    }

    /**
     * 14/11, Luca: tre passi per «il test al posto della soglia», e al «Sì» niente applicato. Una proposta che fa già quello
     * che un'altra chiedeva la fa uscire dal pacchetto mentre entra; rimasta sola, è una proposta sola, senza numeri.
     */
    @Test
    @DisplayName("una proposta che ne rende superflua un'altra dello stesso giro le prende il posto, e da sola non ha numeri")
    void aProposalThatCoversAnotherTakesItsPlace() {
        aNewTurn();

        pending.propose(athlete, conversationId, "SESSION_CHANGE", "{\"b\":2}", GYM_MOVED, turn);
        CoachPendingActions.Proposed covering = pending.propose(athlete, conversationId, "EVENT_CHANGE", "{\"a\":1}",
                TEST_OFF, turn.plusSeconds(2), part -> "SESSION_CHANGE".equals(part.type()));

        assertThat(covering.stored()).isTrue();
        assertThat(covering.pending().type()).isEqualTo("EVENT_CHANGE");
        assertThat(covering.pending().summary()).isEqualTo(TEST_OFF);
        assertThat(covering.pending().createdAt()).as("il momento resta quello della prima: è ancora il suo giro")
                .isEqualTo(turn);
    }

    @Test
    @DisplayName("le parti che la nuova non rende superflue restano, rinumerate")
    void theOthersStayAndAreNumberedAgain() {
        aNewTurn();

        pending.propose(athlete, conversationId, "SESSION_CHANGE", "{\"b\":2}", GYM_MOVED, turn);
        pending.propose(athlete, conversationId, "GOALS_UPDATE", "{\"c\":3}", "Cambiare gli obiettivi.", turn.plusSeconds(1));
        CoachPendingActions.Proposed covering = pending.propose(athlete, conversationId, "EVENT_CHANGE", "{\"a\":1}",
                TEST_OFF, turn.plusSeconds(2), part -> "SESSION_CHANGE".equals(part.type()));

        assertThat(covering.pending().type()).isEqualTo(CoachPendingActions.TOGETHER);
        assertThat(covering.pending().summary()).isEqualTo("1. Cambiare gli obiettivi.\n2. " + TEST_OFF);
    }

    @Test
    @DisplayName("una proposta con risposte sue (il numero di un dolore) non entra in un pacchetto")
    void aQuestionWithItsOwnAnswersStaysAlone() {
        aNewTurn();

        pending.propose(athlete, conversationId, "EVENT_CHANGE", "{\"a\":1}", TEST_OFF, turn);
        CoachPendingActions.Proposed pain = pending.propose(athlete, conversationId, CoachOperations.PAIN_RATE, "{\"p\":1}",
                "Quanto fa male?", turn.plusSeconds(1));

        assertThat(pain.stored()).isFalse();
        assertThat(pain.pending().summary()).isEqualTo(TEST_OFF);
    }

    @Test
    @DisplayName("una proposta già detta, che aspetta il sì: la nuova non ci si attacca")
    void aProposalAlreadyAskedDoesNotGrow() {
        conversation.proposeAction("EVENT_CHANGE", "{\"a\":1}", TEST_OFF, turn);
        ChatMessage asked = new ChatMessage(UUID.randomUUID(), conversationId, athlete, ChatMessage.Role.ASSISTANT,
                "Riepilogo:\n\n" + TEST_OFF + "\n\nConfermi?");
        ReflectionTestUtils.setField(asked, "createdAt", turn.plusSeconds(1));
        when(conversations.lockByIdAndUserId(conversationId, athlete)).thenReturn(Optional.of(conversation));
        when(messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(eq(conversationId), eq(athlete), any()))
                .thenReturn(List.of(asked));

        CoachPendingActions.Proposed other = pending.propose(athlete, conversationId, "SESSION_CHANGE", "{\"b\":2}",
                GYM_MOVED, turn.plusSeconds(60));

        assertThat(other.stored()).isFalse();
        assertThat(other.pending().summary()).isEqualTo(TEST_OFF);
    }
}
