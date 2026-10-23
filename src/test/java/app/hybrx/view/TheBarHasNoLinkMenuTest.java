package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.view.Cascade.Context;
import app.hybrx.view.Cascade.El;
import app.hybrx.view.Cascade.Winner;

/**
 * Tenuta premuta, un'icona della barra non apre il menu dei collegamenti di iPhone.
 *
 * <p>23/10, con la cattura: <i>«Tenendo premuto tasto del microfono svariona così, chiede di aprire link e apre una
 * pagina web. no»</i>. Il microfono e le altre icone sono collegamenti ({@code <a href>}), e iOS mostra l'anteprima
 * della pagina con «Open Link», «Copy Link», «Share…». Chiesto alla cascata, così una regola scritta dopo che lo
 * rimette va rossa; che iPhone lo rispetti si vede solo sul telefono.
 */
class TheBarHasNoLinkMenuTest {

    private static final List<String> BAR = List.of("html", "body", "nav.bottom-bar");

    private static List<El> in(String element) {
        return Cascade.chain(BAR.get(0), BAR.get(1), BAR.get(2), element);
    }

    @Test
    @DisplayName("il microfono e le icone della barra non hanno il menu né il testo da selezionare")
    void noCalloutOnTheBar() throws IOException {
        Cascade css = Cascade.app();
        for (String element : List.of("a#mic-button.mic-fab", "a.bar-icon")) {
            for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
                for (String property : List.of("-webkit-touch-callout", "-webkit-user-select", "user-select")) {
                    Winner winner = css.winner(in(element), property, context);
                    assertThat(winner == null ? null : winner.value())
                            .as("%s, %s", element, property)
                            .isEqualTo("none");
                }
            }
        }
    }
}
