package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Con la tastiera aperta nell'app su iPhone le barre in basso non si vedono</b> (27/11). Luca, con le catture del monitor
 * nutrizionale: aprendo «Registra un pasto» spariva la barra in alto, perché WebKit spostava la pagina in su. Il guscio
 * ora accorcia la pagina sopra la tastiera e scrive {@code keyboard-open} sulla radice (mobile/scripts/prepare.mjs); con
 * la pagina accorciata le due barre in basso starebbero sopra la tastiera, e la tastiera le deve coprire
 * (src/main/resources/CLAUDE.md, «La barra in basso non si muove mai»). Il lato del guscio lo prova
 * mobile/tests/keyboard.test.mjs, con lo stesso nome della classe.
 */
class TheKeyboardCoversTheBottomBarsTest {

    @Test
    @DisplayName("con keyboard-open sulla radice le due barre in basso sono nascoste, senza sono visibili")
    void theBarsHideWithTheKeyboard() throws java.io.IOException {
        Cascade css = Cascade.app();
        for (String bar : new String[] {"nav.bottom-bar", "nav.actions-bar"}) {
            var open = Cascade.chain("html.keyboard-open", "body", bar);
            var closed = Cascade.chain("html", "body", bar);
            assertThat(visibility(css, open)).as(bar + " con la tastiera").isEqualTo("hidden");
            assertThat(visibility(css, closed)).as(bar + " senza").isNotEqualTo("hidden");
        }
    }

    /** La visibilità che vince, o «visible» se nessuna regola la dice. */
    private static String visibility(Cascade css, java.util.List<Cascade.El> chain) {
        Cascade.Winner winner = css.winner(chain, "visibility", Cascade.Context.PHONE);
        return winner == null ? "visible" : winner.value();
    }
}
