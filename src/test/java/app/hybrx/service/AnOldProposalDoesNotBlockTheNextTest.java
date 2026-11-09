package app.hybrx.service;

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

import app.hybrx.model.ChatConversation;
import app.hybrx.model.ChatMessage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;

/**
 * Una proposta che il coach ha lasciato indietro non ferma la prossima (09/11).
 *
 * <p>Luca, in chat: il coach proponeva di togliere la palestra di oggi; poi si è parlato d'altro, e alla fine «Va bene fai
 * così» sulla cancellazione del test di domani. Risposta: <i>«Non sono riuscito a preparare la cancellazione del test dei
 * 5 km di domani: risulta ancora in sospeso una proposta precedente che toglierebbe la palestra di oggi [...] Vuoi prima
 * chiudere quella proposta precedente?»</i> - e i bottoni di quella proposta non c'erano più: dopo un'altra risposta del
 * coach la chat li toglie, perché un sì risponderebbe all'ultima frase (13/10). Una proposta che non si vede e non si può
 * chiudere fermava ogni proposta nuova per 24 ore.
 *
 * <p>Quindi: una proposta dopo la quale il coach ha già scritto altro lascia il posto alla nuova. Due proposte nello
 * stesso giro del modello no: lì la prima non è ancora stata detta, e un «sì» deve valere per una cosa sola.
 */
class AnOldProposalDoesNotBlockTheNextTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();
    private final ChatRepository conversations = mock(ChatRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final CoachPendingActions pending = new CoachPendingActions(conversations, messages);
    private final Instant proposedAt = Instant.parse("2026-11-09T13:05:00Z");
    private final ChatConversation conversation = new ChatConversation(conversationId, athlete, "Ciao");

    private static final String OLD = "Togliere la palestra di oggi.";
    private static final String NEW = "Togliere il test dei 5 km di domani.";

    private void openWith(ChatMessage... newestFirst) {
        conversation.proposeAction("SESSION_CHANGE", "{\"a\":1}", OLD, proposedAt);
        when(conversations.lockByIdAndUserId(conversationId, athlete)).thenReturn(Optional.of(conversation));
        when(messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(eq(conversationId), eq(athlete), any()))
                .thenReturn(List.of(newestFirst));
    }

    private ChatMessage coach(String text, Instant at) {
        ChatMessage message = new ChatMessage(UUID.randomUUID(), conversationId, athlete, ChatMessage.Role.ASSISTANT, text);
        ReflectionTestUtils.setField(message, "createdAt", at);
        return message;
    }

    @Test
    @DisplayName("il coach ha parlato d'altro dopo la proposta: la nuova prende il suo posto")
    void aPassedOverProposalGivesWay() {
        openWith(coach("Non è stata proposta alcuna modifica: la corsa-test resta per domani.", proposedAt.plusSeconds(600)),
                coach("Riepilogo:\n\n" + OLD + "\n\nConfermi?", proposedAt.plusSeconds(1)));

        CoachPendingActions.Proposed proposed = pending.propose(athlete, conversationId, "EVENT_REMOVE", "{\"b\":2}", NEW,
                proposedAt.plusSeconds(900));

        assertThat(proposed.stored()).as("la proposta nuova si scrive").isTrue();
        assertThat(proposed.pending().summary()).isEqualTo(NEW);
    }

    @Test
    @DisplayName("la proposta è ancora l'ultima cosa detta: resta lei, e la nuova aspetta")
    void theVisibleProposalStays() {
        openWith(coach("Riepilogo:\n\n" + OLD + "\n\nConfermi?", proposedAt.plusSeconds(1)));

        CoachPendingActions.Proposed proposed = pending.propose(athlete, conversationId, "EVENT_REMOVE", "{\"b\":2}", NEW,
                proposedAt.plusSeconds(900));

        assertThat(proposed.stored()).isFalse();
        assertThat(proposed.pending().summary()).isEqualTo(OLD);
    }

    @Test
    @DisplayName("due proposte nello stesso giro del modello: la seconda non sostituisce la prima, non ancora detta")
    void twoInOneTurnKeepTheFirst() {
        // L'ultima del coach è del giro di prima: la proposta di adesso non è ancora stata scritta da nessuna parte.
        openWith(coach("Come stai oggi?", proposedAt.minusSeconds(300)));

        CoachPendingActions.Proposed proposed = pending.propose(athlete, conversationId, "EVENT_REMOVE", "{\"b\":2}", NEW,
                proposedAt.plusSeconds(2));

        assertThat(proposed.stored()).isFalse();
        assertThat(proposed.pending().summary()).isEqualTo(OLD);
    }
}
