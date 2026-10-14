package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ChatHistoryService;
import app.hybrx.service.ChatService;
import app.hybrx.service.CoachActionTurns;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.PhotoReadingService;

/**
 * Rispondere dalla home apre subito la chat, e l'attesa si fa li'.
 *
 * <p>Segnalato con due schermate: <i>"quando mando un messaggio di risposta deve aprire subito la
 * chat col mio mess e animazione 'sta scrivendo', invece ora rimane fisso per 10/15 secondi"</i>.
 * {@code /chat/ask} chiamava il modello e reindirizzava <b>dopo</b>, quindi l'atleta restava sulla
 * home a guardare la propria barra di risposta congelata per tutta la risposta, senza niente che
 * dicesse che stava succedendo qualcosa.
 *
 * <p>Non c'era niente di sbagliato nell'attesa - un coach ci mette un momento - solo in dove veniva
 * spesa. Il test tiene ferma la cosa che e' cambiata: da questo metodo <b>non parte nessuna
 * chiamata</b>.
 */
class HomeAnswerOpensTheChatTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID THREAD = UUID.randomUUID();

    private ChatService chat;
    private ChatHistoryService history;
    private ChatController controller;

    @BeforeEach
    void setUp() {
        chat = mock(ChatService.class);
        history = mock(ChatHistoryService.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class, RETURNS_DEEP_STUBS);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "davide@example.com", "Davide", Role.USER));
        when(history.mostRecentConversationId(ATHLETE)).thenReturn(Optional.of(THREAD));

        controller = new ChatController(chat, history, currentUser,
                mock(MessageSource.class), mock(PhotoReadingService.class),
                mock(CoachActionTurns.class), mock(PhotoUploadLimit.class),
                mock(PhotoIntake.class), mock(DashboardCommentService.class, RETURNS_DEEP_STUBS),
                new app.hybrx.util.RateLimiter(), 300, mock(app.hybrx.service.ActivityService.class), new PhotoBatches());
    }

    @Test
    @DisplayName("la risposta dalla home non chiama il modello: reindirizza e basta")
    void nothingIsAskedHere() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.askFromDashboard("Le mie schede non sono per gambe", "LOAD", redirect);

        verify(chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
        assertThat(view)
                .as("si arriva sulla chat: una conversazione sola per atleta (04/10)")
                .isEqualTo("redirect:/chat");
    }

    @Test
    @DisplayName("la domanda viaggia come flash, che vive un redirect solo")
    void theQuestionTravelsAsFlash() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller.askFromDashboard("  Come va la scapola  ", "LOAD", redirect);

        assertThat(redirect.getFlashAttributes().get("pendingAsk"))
                .as("un aggiornamento della pagina non puo' rimandarla, ne' spendere due volte")
                .isEqualTo("Come va la scapola");
        assertThat(redirect.getFlashAttributes().get("pendingBox")).isEqualTo("LOAD");
    }

    @Test
    @DisplayName("un invio vuoto e' uno scivolone: apre la chat e non lascia niente in sospeso")
    void anEmptySendLeavesNothingPending() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.askFromDashboard("   ", "LOAD", redirect);

        assertThat(view).isEqualTo("redirect:/chat");
        assertThat(redirect.getFlashAttributes()).doesNotContainKey("pendingAsk");
        verify(chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    /** Senza thread precedente si arriva comunque sulla chat, con la domanda in mano. */
    @Test
    @DisplayName("nessuna conversazione precedente: la chat si apre lo stesso")
    void withoutAThreadItStillOpens() {
        when(history.mostRecentConversationId(ATHLETE)).thenReturn(Optional.empty());
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        assertThat(controller.askFromDashboard("Ciao", null, redirect)).isEqualTo("redirect:/chat");
        assertThat(redirect.getFlashAttributes().get("pendingAsk")).isEqualTo("Ciao");
    }

}
