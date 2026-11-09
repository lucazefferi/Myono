package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.hybrx.dto.ChatReply;

/**
 * Una conversazione sola per atleta (Luca, 04/10). Fino ad allora {@code /chat?nuova=true} apriva un filo
 * nuovo, il «+» stava in testata, le dieci conversazioni più recenti in fondo, e la prima risposta dava al
 * filo il suo indirizzo ({@code HX-Replace-Url} verso {@code /chat/{id}}): una memoria a compartimenti,
 * perché il coach vede gli ultimi scambi del filo in cui si trova e basta. Ora {@code /chat} è la
 * conversazione dell'atleta, la prima domanda la crea, e ogni risposta torna lì.
 */
class OneConversationPerAthleteTest {

    @Test
    @DisplayName("la pagina ha un titolo e la casella: niente «+», niente elenco, niente «Nuova conversazione»")
    void noPlusNoListNoNewConversation() {
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.history.mostRecentConversationId(CoachPages.ATHLETE)).thenReturn(Optional.empty());

        BodyPages.Answer answer = chat.get("/chat", Map.of());
        String main = CoachPages.render(answer);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.model().get("conversationId")).as("nessun filo finche' nessuno scrive").isNull();
        assertThat(main).contains("Chiedi a Myono").contains("id=\"chat-input\"")
                .doesNotContain("nuova=true").doesNotContain("page-top-sign")
                .doesNotContain("id=\"conversazioni\"").doesNotContain("name=\"conversationId\"");
    }

    @Test
    @DisplayName("senza script ogni risposta torna a /chat: alla risposta, o alla frase del rifiuto con la domanda")
    void everyAnswerComesBackToTheOnePage() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat answered = new CoachPages.Chat().answering(ChatReply.answered(thread));
        assertThat(answered.send(false, null, "message", "Come imposto la settimana?").redirect())
                .isEqualTo("/chat#chat-ultimo");

        CoachPages.Chat refused = new CoachPages.Chat().answering(ChatReply.unavailable("chat.error.dailyCap"));
        BodyPages.Answer back = refused.send(false, null, "message", "Come imposto la settimana?");
        assertThat(back.redirect()).isEqualTo("/chat#chat-errore");
        assertThat(back.flash()).containsEntry("errorKey", "chat.error.dailyCap")
                .containsEntry("chatDraft", "Come imposto la settimana?");
    }

    @Test
    @DisplayName("con lo script l'indirizzo non cambia mai: la pagina e' sempre /chat")
    void theAddressNeverChanges() throws Exception {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.answered(thread));

        MvcResult first = chat.mvc.perform(MockMvcRequestBuilders.multipart("/chat/messages")
                .param("message", "Come imposto la settimana?").header("HX-Request", "true")).andReturn();

        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(first.getResponse().getHeader("HX-Replace-Url")).isNull();
    }

    @Test
    @DisplayName("un indirizzo vecchio, /chat/{id}, apre ancora la conversazione se e' dell'atleta")
    void anOldAddressStillOpens() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();

        BodyPages.Answer answer = chat.get("/chat/" + thread, Map.of());

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.model().get("conversationId")).isEqualTo(thread);
    }
}
