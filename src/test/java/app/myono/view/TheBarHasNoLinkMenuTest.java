package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;
import app.myono.view.Cascade.Winner;

/**
 * Tenuta premuta, un'icona della barra non apre il menu dei collegamenti di iPhone.
 *
 * <p>23/10, con la cattura: <i>«Tenendo premuto tasto del microfono svariona così, chiede di aprire link e apre una
 * pagina web. no»</i>. Il microfono e le altre icone sono collegamenti ({@code <a href>}), e iOS mostra l'anteprima
 * della pagina con «Open Link», «Copy Link», «Share…». Chiesto alla cascata, così una regola scritta dopo che lo
 * rimette va rossa; che iPhone lo rispetti si vede solo sul telefono.
 */
class TheBarHasNoLinkMenuTest {

    /**
     * Ogni comando con la barra che lo porta: le icone nella barra in basso, il microfono e le due tessere nella barra
     * delle azioni (dal 02/11 il microfono e' li', e il «+» ha preso il suo posto).
     */
    private static final List<List<String>> COMMANDS = List.of(
            List.of("nav.bottom-bar", "a.bar-icon"),
            List.of("nav.actions-bar", "a#mic-button.mic-fab"),
            List.of("nav.actions-bar", "a.mic-fab.actions-tile"));

    private static List<El> in(String bar, String element) {
        return Cascade.chain("html", "body", bar, element);
    }

    @Test
    @DisplayName("il microfono e le icone della barra non hanno il menu né il testo da selezionare")
    void noCalloutOnTheBar() throws IOException {
        Cascade css = Cascade.app();
        for (List<String> command : COMMANDS) {
            for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
                for (String property : List.of("-webkit-touch-callout", "-webkit-user-select", "user-select")) {
                    Winner winner = css.winner(in(command.get(0), command.get(1)), property, context);
                    assertThat(winner == null ? null : winner.value())
                            .as("%s, %s", command, property)
                            .isEqualTo("none");
                }
            }
        }
    }
}
