package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ChatReply;

/**
 * Una posta sulla conversazione di un'altra atleta non la raggiunge mai.
 *
 * <p><b>Prima</b> (taglio 7, D5, 26/09) l'id della conversazione viaggiava in un campo nascosto del
 * modulo, e {@code sendMessage} lo controllava con {@code requireOwned}: 404 su quello di un'altra.
 * <b>Dal 04/10</b> l'atleta ha una conversazione sola e l'id non viene più dalla richiesta: il server
 * legge la sua, e un id di un'altra nel modulo è semplicemente ignorato. Non c'è più una porta da
 * difendere, perché non c'è più una chiave che gira.
 */
class AStrangersConversationIsNotAnsweredTest {

    @Test
    @DisplayName("l'id nel modulo non conta: una domanda o un «Sì» vanno sempre sulla conversazione dell'atleta")
    void theDoorIsTheSameAsThePage() {
        UUID mine = UUID.randomUUID();
        UUID strangers = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.answered(mine));
        when(chat.history.mostRecentConversationId(CoachPages.ATHLETE)).thenReturn(Optional.of(mine));
        when(chat.chat.decide(any(), any(), anyString())).thenReturn(ChatReply.answered(mine));

        assertThat(chat.send(true, strangers, "message", "Quanto ho corso?").status()).isEqualTo(200);
        chat.send(true, strangers, "decision", "yes");

        verify(chat.chat).ask(eq(CoachPages.ATHLETE), eq(mine), any(), any(), any(), anyBoolean(), any());
        verify(chat.chat).decide(eq(CoachPages.ATHLETE), eq(mine), eq("yes"));
        verify(chat.chat, never()).ask(any(), eq(strangers), any(), any(), any(), anyBoolean(), any());
        verify(chat.chat, never()).decide(any(), eq(strangers), anyString());
        verify(chat.history, never()).requireOwned(eq(strangers), any());
    }
}
