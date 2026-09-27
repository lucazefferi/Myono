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

    /**
     * <b>La casella a due piani</b>, la richiesta scritta di Luca (<i>«largo quanto il messaggio precedente»</i>,
     * T7-D13): il testo su tutta la prima riga, la graffetta e la freccia sotto. La prova guardava solo che la
     * casella stesse nel flusso, e la casella a un piano ({@code flex: 1 1 0} sul testo) restava verde (verifica
     * delle prove, V15, 27/09). Qui la cascata, sul campo vero dentro al modulo vero, con e senza script.
     */
    @Test
    @DisplayName("la casella a due piani: il campo largo quanto la casella, e la riga che va a capo")
    void theBoxHasTwoFloors() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> form = Cascade.chain("html", "body", "main.app-shell.chat-shell", "div.chat-page",
                "form.chat-form");
        List<Cascade.El> field = new java.util.ArrayList<>(form);
        field.add(Cascade.El.of("textarea#chat-input"));
        for (Cascade.Context context : new Cascade.Context[] {Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT,
                new Cascade.Context(390, true, false)}) {
            assertThat(css.winner(form, "display", context).value()).isEqualTo("flex");
            assertThat(css.winner(form, "flex-wrap", context).value()).as("la riga va a capo").isEqualTo("wrap");
            assertThat(css.winner(field, "flex-basis", context).value()).as("il testo prende tutta la prima riga")
                    .isEqualTo("100%");
        }
    }

    /**
     * La fila di «Sì» e «No» sotto una proposta: una riga, i due bottoni uno accanto all'altro. La {@code fieldset}
     * c'è perché un {@code hx-disabled-elt} li spenga tutti e due (D5), e una {@code fieldset} nuda porta un bordo,
     * un margine e il suo blocco: con {@code display: block} i bottoni andavano uno sotto l'altro, e nessuna prova
     * lo vedeva (verifica delle prove, V25, 27/09).
     */
    @Test
    @DisplayName("«Sì» e «No» in una fila: la fieldset è una riga, senza bordo né margine")
    void theTwoAnswersAreOneRow() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> fieldset = Cascade.chain("html", "body", "main.app-shell.chat-shell", "div.chat-page",
                "div#thread", "form.chat-action-choices", "fieldset");
        for (Cascade.Context context : new Cascade.Context[] {Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT}) {
            assertThat(css.winner(fieldset, "display", context).value()).isEqualTo("flex");
            assertThat(css.winner(fieldset, "border", context)).as("senza il bordo della fieldset")
                    .extracting(Cascade.Winner::value).isEqualTo("0");
            assertThat(Cascade.px(css.winner(fieldset, "margin-top", context))).isZero();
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

    /**
     * Il tetto delle conversazioni è un numero solo, e la frase lo dice a parole: se il numero cambia, la frase
     * va riscritta (verifica delle regole, B2, 27/09: il dieci era scritto tre volte, nel controller, nel
     * template e nel pacchetto, e niente le teneva insieme).
     */
    @Test
    @DisplayName("il tetto delle conversazioni: la frase dice il numero che la pagina usa")
    void theCapSaysItsNumber() throws Exception {
        java.lang.reflect.Field cap = app.hybrx.controller.ChatController.class.getDeclaredField("RECENT_CONVERSATIONS");
        cap.setAccessible(true);
        int number = cap.getInt(null);
        java.util.Map<Integer, String[]> words = java.util.Map.of(10, new String[] {"dieci", "ten"});
        assertThat(words).as("la frase del tetto va riscritta per %d", number).containsKey(number);
        org.springframework.context.support.ResourceBundleMessageSource bundle =
                new org.springframework.context.support.ResourceBundleMessageSource();
        bundle.setBasename("messages");
        bundle.setDefaultEncoding("UTF-8");
        bundle.setFallbackToSystemLocale(false);
        assertThat(bundle.getMessage("chat.previous.cap", null, java.util.Locale.ITALIAN)).contains(words.get(number)[0]);
        assertThat(bundle.getMessage("chat.previous.cap", null, java.util.Locale.ENGLISH)).contains(words.get(number)[1]);
        assertThat(TemplatePages.element(page(number - 1), "id=\"conversazioni\""))
                .as("sotto il tetto la frase non c'è").doesNotContain("più recenti");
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
