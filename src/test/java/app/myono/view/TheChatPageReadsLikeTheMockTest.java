package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


/**
 * {@code /chat} è la pagina 23 del mock (taglio 7, 26/09), resa con il controller vero.
 *
 * <p>La testata fuori dalla conversazione (dal 04/10 senza il `+`: una conversazione sola); la conversazione fuori
 * dalla tessera; la casella <b>nel flusso</b>, sotto il filo, a due piani come prima - la richiesta scritta
 * (<i>«largo quanto il messaggio precedente»</i>) e la regola della barra (la tastiera copre una casella
 * ferma sopra la barra insieme alla barra) vincono sulla pillola ferma del mock; «Hybrx sta scrivendo…» fra
 * il filo e la casella, non sotto la barra; le conversazioni come righe, con «Nuova conversazione» anche in
 * fondo alla pagina.
 */
class TheChatPageReadsLikeTheMockTest {

    @Test
    @DisplayName("la testata: un titolo e una riga; dal 04/10 niente `+` e niente «Conversazioni»")
    void theHeading() {
        String main = page();
        String top = TemplatePages.element(main, "class=\"page-top");

        assertThat(TheCheckUpPageReadsLikeTheMockTest.count(main, "<h1")).isEqualTo(1);
        // Il sottotitolo non c'e' piu' dal 09/11 (Luca: «Elimina queste scritte così recuperiamo spazio per le chat»).
        assertThat(top).contains("Chiedi a Myono").doesNotContain("Sui tuoi allenamenti")
                .doesNotContain("nuova=true").doesNotContain("page-top-sign").doesNotContain("#conversazioni");
        assertThat(main).as("una conversazione sola: nessun elenco in fondo").doesNotContain("id=\"conversazioni\"");
    }

    @Test
    @DisplayName("la conversazione non sta in una tessera, e l'attesa sta fra il filo e la casella")
    void theConversationIsTheWholePage() {
        String main = page();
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

    /** La pagina della conversazione dell'atleta. */
    static String page() {
        CoachPages.Chat chat = new CoachPages.Chat();
        String main = CoachPages.render(chat.get("/chat/" + UUID.randomUUID(), Map.of()));
        return main.substring(main.indexOf("<main"));
    }
}
