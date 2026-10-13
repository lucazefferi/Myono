package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.ChatMessage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;

/**
 * Quando un sì o un no vale per la proposta aperta: quando l'ultima cosa che il coach ha detto la contiene (13/10).
 *
 * <p>Ogni domanda che il server scrive su una proposta - il riepilogo con «Confermi?», la lettura di una foto con la
 * domanda sotto, «quanto fa male?», «prima c'è da chiudere la proposta ancora aperta» - porta il riepilogo intero. Una
 * risposta del modello scritta dopo, no: lì un «no» risponde a lei, e il server non lo applica alla proposta.
 */
class TheLastWordIsTheProposalTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final CoachPendingActions pending = new CoachPendingActions(mock(ChatRepository.class), messages);
    private final CoachPendingActions.Pending proposal = new CoachPendingActions.Pending(
            "SESSION_CHANGE", "Accorciare la corsa di oggi a 4 km.", Instant.now());

    private void newestFirst(ChatMessage... said) {
        when(messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(eq(conversation), eq(athlete), any()))
                .thenReturn(List.of(said));
    }

    private ChatMessage coach(String text) {
        return new ChatMessage(UUID.randomUUID(), conversation, athlete, ChatMessage.Role.ASSISTANT, text);
    }

    private ChatMessage athlete(String text) {
        return new ChatMessage(UUID.randomUUID(), conversation, athlete, ChatMessage.Role.USER, text);
    }

    @Test
    @DisplayName("l'ultima del coach è la proposta: il sì e il no valgono per lei")
    void theProposalWasTheLastWord() {
        newestFirst(coach("Riepilogo:\n\nAccorciare la corsa di oggi a 4 km.\n\nConfermi?"), athlete("Ho male al polpaccio"));

        assertThat(pending.spokenSince(athlete, conversation, proposal)).isFalse();
    }

    @Test
    @DisplayName("il coach ha detto altro dopo: «Vuoi che lasciamo la seduta com'è?» non è la proposta")
    void theCoachSaidSomethingElse() {
        newestFirst(coach("La proposta precedente non è stata applicata. Vuoi che lasciamo la seduta com'è, senza sostituirla?"),
                athlete("Posso correre 5 km sullo sterrato?"),
                coach("Riepilogo:\n\nAccorciare la corsa di oggi a 4 km.\n\nConfermi?"));

        assertThat(pending.spokenSince(athlete, conversation, proposal)).isTrue();
    }

    @Test
    @DisplayName("senza messaggi del coach letti, niente da dire: vale com'era")
    void nothingRead() {
        newestFirst();

        assertThat(pending.spokenSince(athlete, conversation, proposal)).isFalse();
    }
}
