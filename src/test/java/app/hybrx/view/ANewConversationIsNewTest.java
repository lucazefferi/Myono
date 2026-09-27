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
 * «Nuova conversazione» apre una conversazione nuova (taglio 7, D6, 26/09).
 *
 * <p><b>Prima.</b> Il bottone era {@code <a href="/chat">}, e {@code GET /chat} apre la conversazione più
 * recente: dopo la prima non se ne poteva più cominciare un'altra, da nessuna parte. SPECIFICA RF-10:
 * <i>«l'utente può iniziare una nuova conversazione»</i>.
 *
 * <p><b>Ora.</b> {@code /chat?nuova=true} disegna la pagina senza conversazione (un GET che legge e non
 * chiama niente), e la prima domanda crea il filo come prima. La prima risposta di un filo nuovo porta
 * {@code HX-Replace-Url} verso {@code /chat/{id}}, così ricaricare non rimostra una chat vuota (critica
 * della pagina, E2); un rifiuto senza script su una conversazione nuova resta su {@code ?nuova} e non
 * finisce nella vecchia (critica del server, E5). E un valore scritto a mano non è una pagina d'errore.
 */
class ANewConversationIsNewTest {

    @Test
    @DisplayName("con una conversazione vecchia, ?nuova=true apre la pagina senza conversazione")
    void aNewConversationStartsEmpty() {
        CoachPages.Chat chat = new CoachPages.Chat();
        UUID old = UUID.randomUUID();
        when(chat.history.mostRecentConversationId(CoachPages.ATHLETE)).thenReturn(Optional.of(old));

        BodyPages.Answer fresh = chat.get("/chat?nuova=true", Map.of());
        assertThat(fresh.model().get("conversationId")).isNull();
        assertThat(TemplatePages.element(CoachPages.render(fresh), "id=\"conversationId\""))
                .doesNotContain(old.toString());

        BodyPages.Answer latest = chat.get("/chat", Map.of());
        assertThat(latest.model().get("conversationId"))
                .as("e /chat resta la conversazione più recente")
                .isEqualTo(old);
    }

    @Test
    @DisplayName("un valore scritto a mano non è un errore: si apre la conversazione più recente")
    void aTypedValueIsNotAnError() {
        CoachPages.Chat chat = new CoachPages.Chat();
        UUID old = UUID.randomUUID();
        when(chat.history.mostRecentConversationId(CoachPages.ATHLETE)).thenReturn(Optional.of(old));

        BodyPages.Answer typed = chat.get("/chat?nuova=abc", Map.of());
        assertThat(typed.status()).isEqualTo(200);
        assertThat(typed.model().get("conversationId")).isEqualTo(old);
    }

    @Test
    @DisplayName("la prima risposta di un filo nuovo mette il suo indirizzo nella barra")
    void theFirstAnswerGivesTheThreadItsAddress() throws Exception {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.answered(thread));

        MvcResult fresh = chat.mvc.perform(MockMvcRequestBuilders.multipart("/chat/messages")
                .param("message", "Come imposto la settimana?").header("HX-Request", "true")).andReturn();
        assertThat(fresh.getResponse().getHeader("HX-Replace-Url")).isEqualTo("/chat/" + thread);

        MvcResult continued = chat.mvc.perform(MockMvcRequestBuilders.multipart("/chat/messages")
                .param("message", "E la palestra?").param("conversationId", thread.toString())
                .header("HX-Request", "true")).andReturn();
        assertThat(continued.getResponse().getHeader("HX-Replace-Url"))
                .as("un filo che ha già il suo indirizzo non lo cambia")
                .isNull();
    }

    /**
     * Un rifiuto su una conversazione nuova non ha un filo: niente indirizzo nella barra (verifica delle prove,
     * V10, 27/09 - con la condizione sul solo {@code conversationId} la barra diceva {@code /chat/null}, e
     * ricaricare era una pagina d'errore).
     */
    @Test
    @DisplayName("un rifiuto su una conversazione nuova non cambia l'indirizzo: non c'è un filo da nominare")
    void aRefusalOnANewConversationKeepsTheAddress() throws Exception {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.unavailable("chat.error.dailyCap"));

        MvcResult refused = chat.mvc.perform(MockMvcRequestBuilders.multipart("/chat/messages")
                .param("message", "Come imposto la settimana?").header("HX-Request", "true")).andReturn();

        assertThat(refused.getResponse().getStatus()).isEqualTo(200);
        assertThat(refused.getResponse().getHeader("HX-Replace-Url")).isNull();
    }

    @Test
    @DisplayName("senza script un rifiuto su una conversazione nuova resta sulla conversazione nuova")
    void aRefusalOnANewConversationStaysNew() {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.unavailable("chat.error.dailyCap"));
        when(chat.history.mostRecentConversationId(CoachPages.ATHLETE))
                .thenReturn(Optional.of(UUID.randomUUID()));

        BodyPages.Answer refused = chat.send(false, null, "message", "Come imposto la settimana?");

        assertThat(refused.redirect()).startsWith("/chat?nuova=true");
        BodyPages.Answer page = chat.get("/chat?nuova=true", refused.flash());
        assertThat(page.model().get("conversationId"))
                .as("la bozza non finisce nella casella della conversazione vecchia")
                .isNull();
    }
}
