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
     * In the title row, small, the sentence on two lines (11/12, Luca: «fallo un po' più piccolo lì, in alto a destra», and of
     * the two mocks the whole sentence): at 360 it does not fit on one line beside the title.
     */
    @Test
    @DisplayName("«Avvia o registra un allenamento»: nella riga del titolo, il più da 24, la frase su due righe")
    void theAddTileSitsInTheTitleRow() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> head = Cascade.chain("html", "body", "main.app-shell", "section#sezione-allenamenti.card.home-section",
                "div.recent-head");
        assertThat(css.winner(head, "display", PHONE).value()).isEqualTo("flex");
        assertThat(css.winner(head, "justify-content", PHONE).value()).isEqualTo("space-between");
        List<Cascade.El> open = withChild(head, "div.next-commands.next-commands-one.recent-add");
        open = withChild(open, "a.manual-entry.manual-entry-open");
        assertThat(css.winner(open, "min-height", PHONE).value()).isEqualTo("0");
        assertThat(css.winner(open, "padding", PHONE).value()).isEqualTo("4px 8px 4px 4px");
        assertThat(css.winner(withChild(open, "span.manual-entry-plus"), "width", PHONE).value()).isEqualTo("24px");
        assertThat(css.winner(withChild(open, "span.manual-entry-what"), "white-space", PHONE).value()).isEqualTo("normal");
        assertThat(css.winner(withChild(open, "span.manual-entry-what"), "max-width", PHONE).value()).isEqualTo("104px");
    }

    private static List<Cascade.El> withChild(List<Cascade.El> chain, String child) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.addAll(Cascade.chain(child));
        return longer;
    }
}
