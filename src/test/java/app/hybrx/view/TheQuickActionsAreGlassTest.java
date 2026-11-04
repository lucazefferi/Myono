package app.hybrx.view;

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

    @Test
    @DisplayName("«Inizia un allenamento»: vetro, raggio 16, bordo di dettaglio, centrata e rientrata come la tessera")
    void theStartIsGlass() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> box = Cascade.chain("html", "body", "main.app-shell", "div.home-start-workout");
        List<Cascade.El> button = Cascade.chain("html", "body", "main.app-shell", "div.home-start-workout", "a.btn.btn-primary");
        assertThat(css.winner(box, "margin", PHONE).value()).startsWith("0 16px");
        assertThat(css.winner(button, "border-radius", PHONE).value()).isEqualTo("16px");
        assertThat(css.winner(button, "border", PHONE).value()).contains("var(--accent-2)");
        assertThat(css.winner(button, "background", PHONE).value()).as("il fondo velato, non il pieno dell'accento")
                .contains("transparent");
        assertThat(css.winner(button, "justify-content", PHONE).value()).isEqualTo("center");
        List<Cascade.El> icon = Cascade.chain("html", "body", "main.app-shell", "div.home-start-workout", "a.btn.btn-primary",
                "svg.ico");
        assertThat(css.winner(icon, "width", PHONE).value()).isEqualTo("32px");
        assertThat(css.winner(icon, "border-radius", PHONE).value()).isEqualTo("8px");
    }

    @Test
    @DisplayName("«Avvia, registra o programma un'attività»: una riga, il più da 32, la tessera bassa")
    void theAddTileIsOneLine() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> open = Cascade.chain("html", "body", "main.app-shell", "section#sezione-allenamenti.card.home-section",
                "div.next-commands.next-commands-one.recent-add", "a.manual-entry.manual-entry-open");
        assertThat(css.winner(open, "min-height", PHONE).value()).isEqualTo("0");
        assertThat(css.winner(open, "padding", PHONE).value()).isEqualTo("8px 16px 8px 8px");
        assertThat(css.winner(withChild(open, "span.manual-entry-plus"), "width", PHONE).value()).isEqualTo("32px");
        assertThat(css.winner(withChild(open, "span.manual-entry-what"), "white-space", PHONE).value()).isEqualTo("nowrap");
    }

    private static List<Cascade.El> withChild(List<Cascade.El> chain, String child) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.addAll(Cascade.chain(child));
        return longer;
    }
}
