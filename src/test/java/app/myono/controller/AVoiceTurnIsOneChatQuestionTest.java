package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.ChatMessageView;
import app.myono.dto.ChatReply;
import app.myono.model.PlanInForce;
import app.myono.model.Role;
import app.myono.security.AdminAccounts;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ActivityService;
import app.myono.service.ChatHistoryService;
import app.myono.service.ChatService;
import app.myono.service.CoachActionTurns;
import app.myono.service.CoachPendingActions;
import app.myono.service.DashboardCommentService;
import app.myono.service.PlanFeatures;
import app.myono.service.TestPlans;
import app.myono.service.VoiceChat;
import app.myono.util.RateLimiter;

/**
 * <b>Un turno della chat vocale è una domanda della chat, e {@code voice=1} può solo stringere</b> (25/11, in prova).
 *
 * <p>Il segno lo scrive chi manda la richiesta: non apre niente che un messaggio scritto non abbia già, e chi non può
 * fare la chat vocale è fermato prima che qualcosa si scriva o si paghi. La strada dopo è quella di ogni messaggio
 * ({@link ChatService#ask}), con una parola in più: stesso tetto, stessa riga del registro.
 *
 * <p>E il ritmo: quattro turni a voce al minuto. Un telefono che sente la sua stessa voce manderebbe una domanda dopo
 * l'altra, ognuna una chiamata pagata; un turno vero dura più di quindici secondi e non lo tocca mai.
 */
class AVoiceTurnIsOneChatQuestionTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID thread = UUID.randomUUID();
    private final ChatService chat = mock(ChatService.class);
    private final ChatHistoryService history = mock(ChatHistoryService.class);
    private final CoachActionTurns actionTurns = mock(CoachActionTurns.class);
    private final PhotoIntake intake = mock(PhotoIntake.class);
    private final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();

    @BeforeEach
    void theSentences() {
        // Le frasi vere, in italiano qualunque sia la lingua della macchina: il telefono legge quelle.
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        when(intake.from(any(), any())).thenReturn(new PhotoIntake.Taken(List.of(), null));
        when(history.mostRecentConversationId(athlete)).thenReturn(Optional.of(thread));
        when(chat.ask(eq(athlete), eq(thread), any(), any(), any(), anyBoolean(), any(), eq(true)))
                .thenReturn(ChatReply.answered(thread));
        when(chat.ask(eq(athlete), eq(thread), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(ChatReply.answered(thread));
    }

    @AfterEach
    void theLocaleOfBefore() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("chi può fare la chat vocale: la domanda detta va alla chat come turno a voce, una volta")
    void aSpokenQuestionGoesToTheChatOnce() {
        ExtendedModelMap model = new ExtendedModelMap();
        when(history.messagesOf(eq(thread), eq(athlete), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "Come sto andando?", Instant.parse("2026-11-25T09:00:00Z"), List.of(), null, null),
                new ChatMessageView(true, "<p>Bene: tre sedute su tre.</p>", Instant.parse("2026-11-25T09:00:10Z"),
                        List.of(), null, null)));

        send(open(PlanInForce.PRO), "Come sto andando?", "1", null, model);

        verify(chat).ask(eq(athlete), eq(thread), eq("Come sto andando?"), eq(List.of()), any(), eq(true), any(), eq(true));
        verify(chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
        assertThat(model.get("spokenText")).as("il telefono legge la risposta com'è salvata, senza segni")
                .isEqualTo("Bene: tre sedute su tre.");
        assertThat(model.get("voiceNext")).isEqualTo("listen");
    }

    @Test
    @DisplayName("senza voice=1 le stesse parole sono un messaggio scritto, e il filo non porta niente da leggere")
    void withoutTheMarkItIsATypedMessage() {
        ExtendedModelMap model = new ExtendedModelMap();

        send(open(PlanInForce.PRO), "Come sto andando?", null, null, model);

        verify(chat).ask(eq(athlete), eq(thread), eq("Come sto andando?"), eq(List.of()), any(), eq(true), any());
        assertThat(model.get("voiceNext")).isNull();
        assertThat(model.get("spokenText")).isNull();
    }

    @Test
    @DisplayName("chi non la può fare è fermato prima di tutto: niente alla chat, la frase giusta, la chat vocale si chiude")
    void whoCannotIsStoppedFirst() {
        ExtendedModelMap closed = new ExtendedModelMap();
        send(controller(VoiceChat.closed()), "Come sto andando?", "1", null, closed);
        assertThat(closed.get("errorKey")).as("la prova chiusa").isEqualTo(VoiceChat.CLOSED_KEY);
        assertThat(closed.get("voiceNext")).isEqualTo("end");
        assertThat(closed.get("questionKept")).as("la domanda non è nel filo: torna nella casella").isEqualTo(false);

        ExtendedModelMap free = new ExtendedModelMap();
        send(open(PlanInForce.FREE), "Come sto andando?", "1", null, free);
        assertThat(free.get("errorKey")).as("aperta a tutti, ma il Gratuito non ce l'ha")
                .isEqualTo(PlanFeatures.Feature.VOICE_CHAT.messageKey());

        verify(chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any(), anyBoolean());
        verify(chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("quattro turni a voce al minuto: il quinto non arriva alla chat, e la chat vocale si chiude con la sua frase")
    void theFifthSpokenTurnInAMinuteStops() {
        ChatController controller = open(PlanInForce.PRO);
        for (int turn = 0; turn < ChatController.VOICE_TURNS_PER_MINUTE; turn++) {
            send(controller, "Come sto andando oggi?", "1", null, new ExtendedModelMap());
        }
        ExtendedModelMap fifth = new ExtendedModelMap();
        send(controller, "Come sto andando oggi?", "1", null, fifth);

        assertThat(fifth.get("errorKey")).isEqualTo(ChatController.VOICE_TOO_FAST);
        assertThat(fifth.get("voiceNext")).isEqualTo("end");
        verify(chat, times((int) ChatController.VOICE_TURNS_PER_MINUTE))
                .ask(any(), any(), any(), any(), any(), anyBoolean(), any(), eq(true));

        // E il ritmo è della voce: un messaggio scritto subito dopo passa.
        send(controller, "Scrivo, allora.", null, null, new ExtendedModelMap());
        verify(chat).ask(eq(athlete), eq(thread), eq("Scrivo, allora."), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("con una foto voice=1 non vale: è un messaggio scritto con una foto, e il filo non porta niente da leggere")
    void withAPhotoItIsATypedMessage() {
        MockMultipartFile photo = new MockMultipartFile("photo", "IMG_2307.jpg", "image/jpeg", new byte[] {1, 2, 3});
        ExtendedModelMap model = new ExtendedModelMap();

        open(PlanInForce.PRO).sendMessage("Guarda qui", List.of(photo), null, null, "1", "true", model,
                new RedirectAttributesModelMap());

        verify(chat).ask(eq(athlete), eq(thread), eq("Guarda qui"), any(), any(), anyBoolean(), any());
        verify(chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any(), anyBoolean());
        assertThat(model.get("voiceNext")).as("la barra, senza le due parole del server, chiede un tocco").isNull();
    }

    @Test
    @DisplayName("un bottone resta un bottone anche con voice=1: decide lui, e niente passa per un turno a voce")
    void aTapIsNeverASpokenTurn() {
        when(chat.decide(athlete, thread, "yes")).thenReturn(ChatReply.answered(thread));

        send(open(PlanInForce.PRO), null, "1", "yes", new ExtendedModelMap());

        verify(chat).decide(athlete, thread, "yes");
        verify(chat, never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any(), anyBoolean());
    }

    @Test
    @DisplayName("con dei bottoni sotto la risposta il telefono dice di rispondere sullo schermo, e aspetta un tocco")
    void withButtonsUnderTheAnswerTheCallWaits() {
        CoachPendingActions.Pending proposal = mock(CoachPendingActions.Pending.class);
        when(actionTurns.current(athlete, thread)).thenReturn(Optional.of(proposal));
        when(actionTurns.answerable(athlete, thread, proposal)).thenReturn(true);
        ExtendedModelMap model = new ExtendedModelMap();

        send(open(PlanInForce.PRO), "Sposta la corsa a venerdì", "1", null, model);

        assertThat(model.get("spokenText")).as("la frase fissa, non il riepilogo della proposta")
                .isEqualTo(said("chat.voice.answerOnScreen"));
        assertThat(model.get("voiceNext")).isEqualTo("wait");
    }

    @Test
    @DisplayName("una risposta che non arriva chiude la chat vocale con la frase del motivo: mai un altro tentativo")
    void aRefusalEndsTheCall() {
        when(chat.ask(eq(athlete), eq(thread), any(), any(), any(), anyBoolean(), any(), eq(true)))
                .thenReturn(ChatReply.unavailableInThread(thread, "chat.error.providerDown"));
        ExtendedModelMap model = new ExtendedModelMap();

        send(open(PlanInForce.PRO), "Come sto andando?", "1", null, model);

        assertThat(model.get("spokenText")).isEqualTo(said("chat.error.providerDown"));
        assertThat(model.get("voiceNext")).isEqualTo("end");
    }

    /** La frase vera di una chiave: una frase che manca non passerebbe per una frase vuota letta ad alta voce. */
    private String said(String key) {
        String sentence = messages.getMessage(key, null, Locale.ITALIAN);
        assertThat(sentence).as(key).isNotBlank();
        return sentence;
    }

    private void send(ChatController controller, String message, String voice, String decision, ExtendedModelMap model) {
        assertThat(controller.sendMessage(message, null, null, decision, voice, "true", model,
                new RedirectAttributesModelMap())).isEqualTo("fragments/chat-messages :: threadRefresh");
    }

    /** La chat vocale aperta a tutti, con il piano che decide. */
    private ChatController open(PlanInForce plan) {
        return controller(new VoiceChat(TestPlans.on(plan), AdminAccounts.none(), "plans"));
    }

    private ChatController controller(VoiceChat voiceChat) {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class, RETURNS_DEEP_STUBS);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "davide@example.com", "Davide", Role.USER));
        ChatController controller = new ChatController(chat, history, currentUser, messages, actionTurns,
                mock(PhotoUploadLimit.class), intake, mock(DashboardCommentService.class, RETURNS_DEEP_STUBS),
                new RateLimiter(), 300, mock(ActivityService.class), new PhotoBatches());
        controller.setVoiceChat(voiceChat);
        return controller;
    }
}
