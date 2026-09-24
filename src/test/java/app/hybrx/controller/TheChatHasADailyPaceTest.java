package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.ui.ExtendedModelMap;

import app.hybrx.dto.ChatReply;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ChatHistoryService;
import app.hybrx.service.ChatService;
import app.hybrx.service.CoachActionTurns;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.PhotoReadingService;
import app.hybrx.util.RateLimiter;

/**
 * La chat ha un limite al giorno per atleta, e conta anche le risposte fisse.
 *
 * <p><b>Scan S-089.</b> Una domanda fuori tema, una sulla dieta o un «chi sei» ricevono una risposta
 * scritta dal server, senza chiamare il modello: per costruzione non passano da nessun tetto AI. E ogni
 * messaggio scrive due righe, fino a 2.000 caratteri di domanda. Uno script con la sessione riempiva
 * così il volume del database in un'ora o due, senza spendere un centesimo. Il limite sta prima di
 * tutto, anche della lettura delle foto, e vale per ogni messaggio.
 */
class TheChatHasADailyPaceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final long PER_DAY = 3;

    @Test
    @DisplayName("oltre il limite del giorno il messaggio non arriva al servizio, e l'atleta legge perché")
    void pastTheDailyPaceNothingIsWritten() {
        ChatService chat = mock(ChatService.class);
        when(chat.ask(any(), any(), any(), any(), any())).thenReturn(mock(ChatReply.class));
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        ChatController controller = new ChatController(chat, mock(ChatHistoryService.class, RETURNS_DEEP_STUBS),
                currentUser, mock(MessageSource.class), mock(PhotoReadingService.class),
                mock(CoachActionTurns.class), mock(PhotoUploadLimit.class), mock(PhotoIntake.class, RETURNS_DEEP_STUBS),
                mock(DashboardCommentService.class, RETURNS_DEEP_STUBS), new RateLimiter(), PER_DAY);

        ExtendedModelMap last = new ExtendedModelMap();
        for (int i = 0; i <= PER_DAY; i++) {
            last = new ExtendedModelMap();
            controller.sendMessage("Chi era Napoleone?", List.of(), null, null, last);
        }

        verify(chat, times((int) PER_DAY)).ask(any(), any(), any(), any(), any());
        assertThat(last.getAttribute("errorKey")).isEqualTo("chat.error.dailyLimit");
    }
}
