package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I quadrati delle righe di comando della home sono nel colore di dettaglio (05/11, Luca, sul mock dei tre quadrati cerchiati
 * - «Crea un piano», «Avvia, registra o programma un'attività», «Registra un allenamento»: «Color dettaglio», «Fissa una gara
 * rimane accento», «Colore dettaglio per ora solo lì»). Pieni come un bottone da premere, con l'inchiostro scuro sopra; la
 * bandierina di «Fissa una gara o un evento» resta nell'accento velato. Chiesto alla cascata, sulla catena vera.
 */
class TheCommandSquaresWearTheDetailTest {

    private static List<Cascade.El> square(String row, String square) {
        return Cascade.chain("html", "body", "main.app-shell", row, "a.manual-entry.manual-entry-open", square);
    }

    @Test
    @DisplayName("il «+» e la spunta delle righe di comando della home: pieni nel colore di dettaglio, inchiostro scuro")
    void theSquaresAreTheDetail() throws Exception {
        Cascade css = Cascade.app();
        for (List<Cascade.El> chain : List.of(square("div.next-commands", "span.manual-entry-plus"),
                square("div.next-commands.next-commands-one.recent-add", "span.manual-entry-plus"),
                square("div.next-commands.next-commands-one", "span.manual-entry-plus.manual-entry-done"))) {
            assertThat(css.winner(chain, "background", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-2)");
            assertThat(css.winner(chain, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--on-accent-2)");
        }
    }

    @Test
    @DisplayName("la bandierina di «Fissa una gara» resta nell'accento")
    void theFlagKeepsTheAccent() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> flag = square("div.next-commands", "span.manual-entry-plus.manual-entry-flag");
        assertThat(css.winner(flag, "background", Cascade.Context.PHONE).value()).contains("var(--accent)")
                .doesNotContain("accent-2");
        assertThat(css.winner(flag, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
    }
}
