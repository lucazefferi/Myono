package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ChatMessageView;
import app.hybrx.dto.ChatTurnContext;

/**
 * <b>Sopra la risposta, il contesto che il modello ha avuto</b> (04/10, Luca: <i>«sarebbe bello che sopra
 * ogni messaggio della chat ci sia il contesto che il modello ha usato per rispondere»</i>), per gli account
 * di {@code AI_CONTEXT_ACCOUNTS}: una piega chiusa sotto «Hybrx 15:06» e sopra il testo, ogni pezzo chiuso a
 * sua volta. Testo e mai HTML: dentro ci sono le parole dell'atleta e quello che gli strumenti hanno
 * restituito.
 */
class TheContextSitsAboveTheReplyTest {

    private static final Instant NOW = Instant.parse("2026-10-04T13:06:00Z");

    private static String chatWith(ChatTurnContext context) throws Exception {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.history.messagesOf(eq(thread), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "FC medio?", NOW, List.of(), null, null, null),
                new ChatMessageView(true, "<p>A luglio la media era 158 bpm.</p>", NOW.plusSeconds(9), List.of(),
                        null, null, context)));
        return TemplatePages.element(CoachPages.render(chat.get("/chat/" + thread, Map.of())), "id=\"chat-ultimo\"");
    }

    @Test
    @DisplayName("la piega sta sopra il testo, chiusa, con i dati, le cifre, gli strumenti, le regole e la storia")
    void theFoldIsAboveTheText() throws Exception {
        String reply = chatWith(new ChatTurnContext("--- BEGIN ATHLETE DATA ---\nnota: <b>ginocchio</b>",
                "WEIGHT TREND 78.4 kg", "You are Hybrx.", 20,
                List.of(new ChatTurnContext.ToolUse("getRecentWorkouts", "{\"limit\":5}", "{\"workouts\":[]}"))));

        assertThat(reply).contains("<details class=\"turn-context\">").contains("Contesto usato")
                .contains("Dati dell&#39;atleta, come li ha letti il modello").contains("Cifre del server")
                .contains("Strumenti chiamati (1)").contains("getRecentWorkouts")
                .contains("Regole e messaggio di sistema").contains("You are Hybrx.")
                .contains("Sono andati con lei i 20 messaggi prima di questo");
        assertThat(reply.indexOf("turn-context")).as("sopra il testo della risposta")
                .isLessThan(reply.indexOf("158 bpm"));
        assertThat(reply).as("le parole dell'atleta come testo").contains("nota: &lt;b&gt;ginocchio&lt;/b&gt;")
                .doesNotContain("<b>ginocchio</b>");
        assertThat(reply).as("chiusa: nessuna piega aperta").doesNotContain("<details class=\"turn-context\" open");
    }

    @Test
    @DisplayName("senza contesto - chi non è nell'elenco, o dopo quattordici giorni - niente piega")
    void noContextNoFold() throws Exception {
        assertThat(chatWith(null)).doesNotContain("turn-context");
    }

    @Test
    @DisplayName("senza strumenti e senza cifre, i loro pezzi non ci sono")
    void onlyWhatThereIs() throws Exception {
        String reply = chatWith(new ChatTurnContext("--- BEGIN ATHLETE DATA ---", null, "You are Hybrx.", 1, List.of()));

        assertThat(reply).contains("Dati dell&#39;atleta").doesNotContain("Cifre del server")
                .doesNotContain("Strumenti chiamati").contains("È andato con lei il messaggio prima di questo");
    }
}
