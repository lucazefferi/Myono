package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ChatReply;
import app.myono.view.BodyPages;
import app.myono.view.CoachPages;

/**
 * La chat ha un limite al giorno per atleta, e conta anche le risposte fisse.
 *
 * <p><b>Scan S-089.</b> Una domanda fuori tema, una sulla dieta o un «chi sei» ricevono una risposta
 * scritta dal server, senza chiamare il modello: per costruzione non passano da nessun tetto AI. E ogni
 * messaggio scrive due righe, fino a 2.000 caratteri di domanda. Uno script con la sessione riempiva
 * così il volume del database in un'ora o due, senza spendere un centesimo. Il limite sta prima di
 * tutto, anche della lettura delle foto, e vale per ogni messaggio.
 *
 * <p><b>Riscritta il 26/09 (taglio 7)</b>, per HTTP sul controller vero: la firma è cambiata (la decisione
 * dei bottoni, l'intestazione di htmx, il flash del PRG) e la chiave del rifiuto senza script sta nel
 * flash. <b>E anche un «Sì» è un messaggio</b>: la decisione dei bottoni passa dallo stesso limite, prima
 * di arrivare al servizio (critica del server, E7).
 */
class TheChatHasADailyPaceTest {

    private static final long PER_DAY = 3;

    @Test
    @DisplayName("oltre il limite del giorno il messaggio non arriva al servizio, e l'atleta legge perché")
    void pastTheDailyPaceNothingIsWritten() {
        CoachPages.Chat chat = new CoachPages.Chat(PER_DAY).answering(ChatReply.answered(UUID.randomUUID()));

        BodyPages.Answer last = null;
        for (int i = 0; i <= PER_DAY; i++) {
            last = chat.send(true, null, "message", "Chi era Napoleone?");
        }

        verify(chat.chat, times((int) PER_DAY)).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
        assertThat(last.model().get("errorKey")).isEqualTo("chat.error.dailyLimit");
    }

    @Test
    @DisplayName("senza script il rifiuto del limite arriva nel flash, sulla pagina")
    void withoutAScriptTheRefusalIsInTheFlash() {
        CoachPages.Chat chat = new CoachPages.Chat(PER_DAY).answering(ChatReply.answered(UUID.randomUUID()));

        BodyPages.Answer last = null;
        for (int i = 0; i <= PER_DAY; i++) {
            last = chat.send(false, null, "message", "Chi era Napoleone?");
        }

        verify(chat.chat, times((int) PER_DAY)).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
        assertThat(last.flash()).containsEntry("errorKey", "chat.error.dailyLimit");
    }

    @Test
    @DisplayName("anche «Sì» conta: oltre il limite la decisione non arriva al servizio")
    void aDecisionCountsToo() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat(PER_DAY);
        when(chat.chat.decide(any(), any(), anyString())).thenReturn(ChatReply.answered(thread));

        BodyPages.Answer last = null;
        for (int i = 0; i <= PER_DAY; i++) {
            last = chat.send(true, thread, "decision", "yes");
        }

        verify(chat.chat, times((int) PER_DAY)).decide(any(), any(), anyString());
        verify(chat.chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
        assertThat(last.model().get("errorKey")).isEqualTo("chat.error.dailyLimit");
    }
}
