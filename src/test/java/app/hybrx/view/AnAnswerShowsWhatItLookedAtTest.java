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

/**
 * La riga del server sotto la risposta del coach si vede, dentro alla sua bolla, ed è testo.
 *
 * <p>Luca, 04/10: <i>«ci deve essere scritto sempre in che periodo il bot ha guardato in modo automatico»</i>.
 * La frase la scrive {@code LookedAt}; qui la pagina che la mostra.
 */
class AnAnswerShowsWhatItLookedAtTest {

    private static final String LOOKED_AT = "Risposta generata guardando il riassunto degli ultimi 6 mesi e, nel "
            + "dettaglio, le ultime 5 sedute (dal 28/09 al 03/10).";

    @Test
    @DisplayName("sotto la risposta del coach, la riga di cosa ha guardato; sotto la domanda niente")
    void theLineIsUnderTheAnswer() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();
        Instant now = Instant.parse("2026-10-04T13:06:00Z");
        when(chat.history.messagesOf(eq(thread), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "FC medio?", now, List.of(), null, null, null),
                new ChatMessageView(true, "<p>A luglio la media era 158 bpm.</p>", now.plusSeconds(9), List.of(),
                        LOOKED_AT + " <b>no</b>", null, null)));

        String page = CoachPages.render(chat.get("/chat/" + thread, Map.of()));

        String answer = TemplatePages.element(page, "id=\"chat-ultimo\"");
        assertThat(answer).contains("158 bpm").contains("class=\"bubble-looked\"").contains(LOOKED_AT);
        assertThat(answer).as("testo, non HTML: la frase è del server, ma passa per il testo")
                .contains("&lt;b&gt;no&lt;/b&gt;");
        assertThat(page.split("class=\"bubble-looked\"", -1)).as("una riga sola, sotto la risposta").hasSize(2);
    }
}
