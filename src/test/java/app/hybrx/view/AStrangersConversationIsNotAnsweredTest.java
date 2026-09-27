package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ChatReply;
import app.hybrx.exception.NotFoundException;

/**
 * Una posta sulla conversazione di un'altra atleta si ferma alla porta, come la pagina (taglio 7, D5,
 * 26/09).
 *
 * <p><b>Prima.</b> La pagina di una conversazione controllava di chi fosse, la posta no: l'id di un'altra
 * tornava nel campo nascosto del modulo, e da lì una domanda o un «Sì» arrivavano al servizio, che
 * filtrava per atleta a valle. Con i bottoni la risposta sarebbe stata «la proposta è scaduta» detta su
 * una conversazione non sua. <b>Ora</b> {@code sendMessage} chiama {@code requireOwned} prima di tutto:
 * lo stesso 404 di una conversazione che non esiste, nessun servizio chiamato, nessun messaggio contato.
 */
class AStrangersConversationIsNotAnsweredTest {

    @Test
    @DisplayName("una domanda o un «Sì» su una conversazione non sua: 404, e il servizio non la vede")
    void theDoorIsTheSameAsThePage() {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.answered(UUID.randomUUID()));
        UUID strangers = UUID.randomUUID();
        doThrow(new NotFoundException("no")).when(chat.history).requireOwned(strangers, CoachPages.ATHLETE);

        for (String[] fields : new String[][] {{"message", "Quanto ho corso?"}, {"decision", "yes"}}) {
            assertThatThrownBy(() -> chat.send(true, strangers, fields))
                    .rootCause().isInstanceOf(NotFoundException.class);
        }
        verify(chat.chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean());
        verify(chat.chat, never()).decide(any(), any(), anyBoolean());

        UUID mine = UUID.randomUUID();
        assertThat(chat.send(true, mine, "message", "Quanto ho corso?").status())
                .as("la sua passa").isEqualTo(200);
    }
}
