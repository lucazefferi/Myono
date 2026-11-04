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
import app.hybrx.model.AppSection;
import app.hybrx.model.ChatMessage;

/**
 * <b>Dopo il «Sì», il foglio della data</b> (04/11, Luca: <i>«Coach deve poter togliere una data gara o evento tramite
 * chat idem metterle, sempre chiedendo conferma a utente e dopo conferma utente aprirgli il form per poterle modificare in
 * caso di errore»</i>). Sotto «Fatto» c'è «Correggi la data», che apre il foglio di quella data su «Gare, eventi e
 * obiettivi» con ogni campo. L'id lo scrive il server accanto alle sezioni della risposta, e torna com'era.
 */
class ADateFromTheChatOpensItsSheetTest {

    private static final Instant NOW = Instant.parse("2026-11-04T10:00:00Z");

    @Test
    @DisplayName("l'id della data sta accanto alle sezioni e torna com'era; le sezioni non lo prendono per una di loro")
    void theDateTravelsBesideTheSections() {
        UUID eventId = UUID.randomUUID();
        ChatMessage reply = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ChatMessage.Role.ASSISTANT, "Fatto: la data è segnata.");
        reply.offerSections(List.of(AppSection.DATES));
        reply.offerEventToEdit(eventId);

        assertThat(reply.eventToEdit()).isEqualTo(eventId);
        assertThat(reply.offeredSections()).containsExactly(AppSection.DATES);
    }

    @Test
    @DisplayName("sotto la risposta del coach, «Correggi la data» apre il foglio di quella data")
    void theReplyCarriesTheButton() throws Exception {
        UUID thread = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.history.messagesOf(eq(thread), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "Sì", NOW, List.of(), null, null),
                new ChatMessageView(true, "<p>Fatto: la data è segnata.</p>", NOW.plusSeconds(2), List.of(), null, null,
                        eventId)));

        String reply = TemplatePages.element(CoachPages.render(chat.get("/chat/" + thread, Map.of())),
                "id=\"chat-ultimo\"");
        assertThat(reply).contains("href=\"/events?edit=" + eventId + "&amp;from=programma#evento\"")
                .contains(">Correggi la data<");
    }
}
