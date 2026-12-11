package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le azioni rapide della home sono tessere di vetro (04/11, Luca: «L'effetto Liquid Glass è molto bello potremmo espanderlo
 * alle altre pillole di azione rapida come "inizia un allenamento" [...] che ora è tonda e fa schifo», «Centrato e card larga
 * come quella di avvia registra o programma un'attività», «Fai i bordi color dettaglio»), e «Avvia, registra o programma
 * un'attività» sta su una riga con il più da 32 («Il testo sta su una riga sola [...] Ridimensiona anche il bottone + e rendi
 * la card meno alta»). Chiesto alla cascata, sulla catena vera.
 */
class TheQuickActionsAreGlassTest {

    private static final Cascade.Context PHONE = Cascade.Context.PHONE;

    /**
     * In the title row, on the right: only the square, on the photo (11/12, Luca: «copre troppo l'immagine sotto e fa schifo»;
     * before, the whole sentence on two lines in a tile). The words stay for a screen reader, the target is 44 points.
     */
    @Test
    @DisplayName("«Avvia o registra un allenamento»: nella riga del titolo, il solo quadrato da 32 in un bersaglio da 44")
    void theAddSquareSitsInTheTitleRow() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> head = Cascade.chain("html", "body", "main.app-shell", "section#sezione-allenamenti.card.home-section",
                "div.recent-head");
        assertThat(css.winner(head, "display", PHONE).value()).isEqualTo("flex");
        assertThat(css.winner(head, "justify-content", PHONE).value()).isEqualTo("space-between");
        List<Cascade.El> open = withChild(head, "div.next-commands.next-commands-one.recent-add");
        open = withChild(open, "a.manual-entry.manual-entry-open");
        for (Cascade.Context where : List.of(PHONE)) {
            assertThat(css.winner(open, "min-width", where).value()).isEqualTo("44px");
            assertThat(css.winner(open, "min-height", where).value()).isEqualTo("44px");
            assertThat(css.winner(open, "background", where).value()).as("no tile over the photo").isEqualTo("none");
        }
        assertThat(css.winner(withChild(open, "span.manual-entry-plus"), "width", PHONE).value()).isEqualTo("32px");
        assertThat(css.winner(withChild(open, "span.manual-entry-what"), "clip-path", PHONE).value())
                .as("the words are there for a screen reader, not on the photo").isEqualTo("inset(50%)");
    }

    private static List<Cascade.El> withChild(List<Cascade.El> chain, String child) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.addAll(Cascade.chain(child));
        return longer;
    }
}
