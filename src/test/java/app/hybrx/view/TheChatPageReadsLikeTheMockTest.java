package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ConversationSummary;

/**
 * {@code /chat} è la pagina 23 del mock (taglio 7, 26/09), resa con il controller vero.
 *
 * <p>La testata fuori dalla conversazione con il `+` di una conversazione nuova; la conversazione fuori
 * dalla tessera; la casella <b>nel flusso</b>, sotto il filo, a due piani come prima - la richiesta scritta
 * (<i>«largo quanto il messaggio precedente»</i>) e la regola della barra (la tastiera copre una casella
 * ferma sopra la barra insieme alla barra) vincono sulla pillola ferma del mock; «Hybrx sta scrivendo…» fra
 * il filo e la casella, non sotto la barra; le conversazioni come righe, con «Nuova conversazione» anche in
 * fondo alla pagina.
 */
class TheChatPageReadsLikeTheMockTest {

    @Test
    @DisplayName("la testata: un titolo, una riga, il `+` verso una conversazione nuova, e «Conversazioni»")
    void theHeading() {
        String main = page(3);
        String top = TemplatePages.element(main, "class=\"page-top");

        assertThat(TheCheckUpPageReadsLikeTheMockTest.count(main, "<h1")).isEqualTo(1);
        assertThat(top).contains("Chiedi a Hybrx").contains("Sui tuoi allenamenti, i dati, la settimana.")
                .contains("href=\"/chat?nuova=true\"").contains("aria-label=\"Nuova conversazione\"")
                .contains("href=\"#conversazioni\"");
    }

    @Test
    @DisplayName("la conversazione non sta in una tessera, e l'attesa sta fra il filo e la casella")
    void theConversationIsTheWholePage() {
        String main = page(3);
        String chat = TemplatePages.element(main, "class=\"chat-page");

        assertThat(chat.substring(0, chat.indexOf('>'))).doesNotContainPattern("\\bcard\\b");
        int thread = chat.indexOf("id=\"thread\"");
        int typing = chat.indexOf("id=\"typing\"");
        int box = chat.indexOf("class=\"chat-form\"");
        assertThat(thread).isLessThan(typing);
        assertThat(typing).as("l'attesa sopra la casella").isLessThan(box);
    }

    @Test
    @DisplayName("la casella è nel flusso: nessuna posizione fissa nella cascata, con e senza script")
    void theBoxIsInTheFlow() throws IOException {
        Cascade css = Cascade.app();
        for (Cascade.Context context : new Cascade.Context[] {Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT}) {
            Cascade.Winner position = css.winner(Cascade.chain("html", "body", "main.app-shell.chat-shell",
                    "div.chat-page", "form.chat-form"), "position", context);
            assertThat(position == null ? "static" : position.value()).isNotIn("fixed", "sticky", "absolute");
        }
    }

    @Test
    @DisplayName("le conversazioni sono righe, con il giorno a destra; «Nuova conversazione» anche in fondo; il tetto detto")
    void theConversationsAreRows() {
        String list = TemplatePages.element(page(10), "id=\"conversazioni\"");

        assertThat(TheCheckUpPageReadsLikeTheMockTest.count(list, "class=\"record-tile conversation-row\"")).isEqualTo(10);
        assertThat(list).contains("class=\"record-state\"").contains("Qui le dieci più recenti.")
                .contains("href=\"/chat?nuova=true\"");
        assertThat(TemplatePages.element(page(3), "id=\"conversazioni\"")).doesNotContain("dieci più recenti");
    }

    /** La pagina di una conversazione, con quante conversazioni precedenti si vuole. */
    static String page(int conversations) {
        CoachPages.Chat chat = new CoachPages.Chat();
        List<ConversationSummary> earlier = IntStream.range(0, conversations)
                .mapToObj(i -> new ConversationSummary(UUID.randomUUID(), "Domanda numero " + i,
                        Instant.parse("2026-09-20T08:00:00Z").plusSeconds(3600L * i)))
                .toList();
        when(chat.history.recentConversations(any(), any())).thenReturn(earlier);
        String main = CoachPages.render(chat.get("/chat/" + UUID.randomUUID(), Map.of()));
        return main.substring(main.indexOf("<main"));
    }
}
