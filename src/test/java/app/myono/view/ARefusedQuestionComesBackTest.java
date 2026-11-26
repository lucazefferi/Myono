package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ChatReply;
import app.myono.dto.TextLimits;

/**
 * Una domanda rifiutata prima di essere salvata torna a chi l'ha scritta (taglio 7, D1 e D2, 26/09).
 *
 * <p><b>Prima.</b> {@code /chat}, 368 caratteri scritti, tocco sulla freccia: il server rispondeva «Myono
 * non è disponibile al momento.», la casella era vuota, la bolla provvisoria sparita, e il messaggio non
 * era da nessuna parte - a 390 e a 360 punti. Stessa strada per ogni rifiuto che arriva prima di salvare
 * la domanda: il tetto delle 25, il ritmo al minuto, i 300 messaggi del giorno, le foto rifiutate. E senza
 * script «Invia» portava su {@code /chat/messages}, il frammento nudo del filo: niente pagina, niente
 * casella, il messaggio perso.
 *
 * <p><b>Ora.</b> Con lo script il server dice solo <i>se</i> ha tenuto la domanda
 * ({@code data-question-kept="false"} sul filo di un rifiuto), e il testo lo rimette lo script, che lo
 * aveva tolto: nessun testo dell'atleta torna nella risposta HTMX (critica del server, E4). Senza script
 * il POST fa PRG verso la pagina della conversazione, con la frase e la bozza in flash, tagliata un
 * carattere oltre la casella prima del flash (S-201), e la pagina la rimette nella casella.
 */
class ARefusedQuestionComesBackTest {

    private static final String QUESTION = "Sabato ho il lungo di diciotto chilometri ma da martedì il ginocchio "
            + "destro mi dà fastidio quando scendo le scale. Riesco a farlo o conviene accorciarlo?";

    @Test
    @DisplayName("con lo script: il filo di un rifiuto dice che la domanda non è stata tenuta, e non riporta il testo")
    void withTheScriptTheThreadSaysTheQuestionWasNotKept() {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.unavailable("chat.error.dailyCap"));

        BodyPages.Answer answer = chat.send(true, null, "message", QUESTION);
        String thread = CoachPages.render(answer);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.redirect()).isNull();
        assertThat(TemplatePages.element(thread, "id=\"thread\""))
                .as("il filo del rifiuto lo dice, e lo script rimette il testo che aveva tolto")
                .contains("data-question-kept=\"false\"")
                .contains("Hai usato i messaggi disponibili per ora");
        assertThat(thread)
                .as("il testo dell'atleta non torna nella risposta: lo riscriverebbe sopra a quello nuovo")
                .doesNotContain("diciotto chilometri");
    }

    @Test
    @DisplayName("con lo script: una domanda tenuta (risposta o errore nel filo) non porta il segno")
    void aKeptQuestionCarriesNoMark() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat answered = new CoachPages.Chat().answering(ChatReply.answered(thread));
        assertThat(CoachPages.render(answered.send(true, thread, "message", QUESTION)))
                .doesNotContain("data-question-kept");

        CoachPages.Chat failed = new CoachPages.Chat()
                .answering(ChatReply.unavailableInThread(thread, "chat.error.providerDown"));
        assertThat(CoachPages.render(failed.send(true, thread, "message", QUESTION)))
                .as("la domanda è nel filo: non c'è niente da rimettere")
                .doesNotContain("data-question-kept");
    }

    @Test
    @DisplayName("senza script: una pagina vera, la frase e la domanda rimessa nella casella")
    void withoutAScriptItIsAPageWithTheQuestionBack() {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.unavailable("chat.error.dailyCap"));

        BodyPages.Answer refused = chat.send(false, null, "message", QUESTION);

        assertThat(refused.redirect())
                .as("mai il frammento nudo: si torna alla pagina, alla frase")
                .isEqualTo("/chat#chat-errore");
        assertThat(refused.flash())
                .containsEntry("errorKey", "chat.error.dailyCap")
                .containsEntry("chatDraft", QUESTION);

        BodyPages.Answer page = chat.get("/chat", refused.flash());
        String main = CoachPages.render(page);
        assertThat(TemplatePages.element(main, "id=\"chat-input\""))
                .as("la domanda torna nella casella")
                .contains("diciotto chilometri");
        assertThat(TemplatePages.element(main, "id=\"chat-errore\""))
                .contains("Hai usato i messaggi disponibili per ora");
    }

    @Test
    @DisplayName("senza script, in una conversazione: si torna a lei, e la bozza è tagliata un carattere oltre la casella")
    void theDraftIsCutBeforeTheFlash() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.unavailable("chat.error.tooLong"));
        String huge = "a".repeat(TextLimits.CHAT_QUESTION * 50);

        BodyPages.Answer refused = chat.send(false, thread, "message", huge);

        assertThat(refused.redirect()).isEqualTo("/chat#chat-errore");
        assertThat((String) refused.flash().get("chatDraft"))
                .as("un megabyte a POST non va in sessione (S-201): un carattere oltre la casella, perché un "
                        + "rifiuto per la lunghezza resti un rifiuto")
                .hasSize(TextLimits.CHAT_QUESTION + 1);
    }

    @Test
    @DisplayName("la bozza è quello che l'atleta ha scritto: una foto sola non rimette la frase del pacchetto")
    void aPhotoAloneLeavesNoDraft() {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.unavailable("ai.plan.photosDayReached"));
        org.mockito.Mockito.when(chat.intake.from(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new app.myono.controller.PhotoIntake.Taken(java.util.List.of(
                        new app.myono.dto.UploadedImage("image/jpeg", new byte[] {1, 2, 3})), null));

        // Senza il campo, e con il campo vuoto come lo manda un browser: né la frase del server, né una
        // bozza di spazi che riempirebbe la casella di niente.
        for (String message : new String[] {null, "", "  "}) {
            BodyPages.Answer refused = chat.sendWithPhoto(false, message);

            assertThat(refused.flash()).containsEntry("errorKey", "ai.plan.photosDayReached");
            assertThat(refused.flash().get("chatDraft"))
                    .as("«Guarda questa foto» l'ha scritta il server, non l'atleta («%s»)", message)
                    .isNull();
        }
        // E la riga del server va al servizio detta tale: non si legge per le note (verifica del server, D4).
        org.mockito.Mockito.verify(chat.chat, org.mockito.Mockito.times(3)).ask(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    @DisplayName("una foto con parole: le parole sono dell'atleta, e il servizio lo sa")
    void aPhotoWithWordsIsTheirs() {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.answered(UUID.randomUUID()));
        org.mockito.Mockito.when(chat.intake.from(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new app.myono.controller.PhotoIntake.Taken(java.util.List.of(
                        new app.myono.dto.UploadedImage("image/jpeg", new byte[] {1, 2, 3})), null));

        chat.sendWithPhoto(false, "Il ginocchio dopo il lungo");

        org.mockito.Mockito.verify(chat.chat).ask(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("Il ginocchio dopo il lungo"), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(true), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    @DisplayName("senza script, una risposta arrivata: la pagina della conversazione, all'ultimo messaggio")
    void withoutAScriptAnAnswerIsAPage() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.answered(thread));

        BodyPages.Answer answered = chat.send(false, null, "message", QUESTION);

        assertThat(answered.redirect())
                .as("la pagina, aperta sulla risposta: senza script nessuno la porta in fondo")
                .isEqualTo("/chat#chat-ultimo");
        assertThat(answered.flash()).doesNotContainKey("chatDraft").doesNotContainKey("errorKey");

        java.time.Instant now = java.time.Instant.parse("2026-09-26T07:30:00Z");
        org.mockito.Mockito.when(chat.history.messagesOf(org.mockito.ArgumentMatchers.eq(thread),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(java.util.List.of(
                        new app.myono.dto.ChatMessageView(false, QUESTION, now, java.util.List.of(), null, null),
                        new app.myono.dto.ChatMessageView(true, "<p>Accorcialo a dodici, in piano.</p>",
                                now.plusSeconds(9), java.util.List.of(), null, null)));
        String page = CoachPages.render(chat.get("/chat/" + thread, java.util.Map.of()));
        assertThat(TemplatePages.element(page, "id=\"chat-ultimo\""))
                .as("l'ancora c'è, sull'ultimo messaggio")
                .contains("Accorcialo a dodici");
    }
}
