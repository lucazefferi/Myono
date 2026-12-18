package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 18/12: <i>«in animazione di attesa quando una scheda è pronta fai apparire un mini taccuino (uguale a icona grossa che
 * c'è ora in animazione attesa) con scritto tipo "scheda 1 pronta" poi appare il secondo taccuino "scheda 2 pronta" e alla fine
 * "piano pronto"»</i>. The page draws the notebooks ready so far; each poll adds only the new ones, at the end of the list, and
 * says how many the page has.
 */
class TheWaitShowsTheCardsReadyTest {

    private static Map<String, Object> waiting(int from, int to, boolean last) {
        Map<String, Object> model = new HashMap<>();
        model.put("planWait", true);
        model.put("readyFrom", from);
        model.put("readyTo", to);
        if (last) {
            model.put("planFinal", true);
        }
        return model;
    }

    @Test
    @DisplayName("la pagina disegna i taccuini pronti, e il poller dice quanti ne ha")
    void thePageDrawsTheReadyOnes() {
        String page = TemplatePages.main("training/plan-proposal-wait", waiting(1, 1, false));
        String list = TemplatePages.element(page, "id=\"proposal-ready\"");
        assertThat(list).contains("Scheda 1 pronta").doesNotContain("Scheda 2 pronta").doesNotContain("Piano pronto");
        assertThat(page).contains("/piani/proposta/schede?pronte=1");
    }

    @Test
    @DisplayName("un giro aggiunge solo i taccuini nuovi, in fondo, e alla fine «Piano pronto»")
    void aPollAddsOnlyTheNewOnes() {
        String polled = TemplatePages.view("training/plan-proposal-wait :: polled", waiting(2, 3, false));
        assertThat(polled).contains("hx-swap-oob=\"beforeend:#proposal-ready\"")
                .doesNotContain("Scheda 1 pronta").contains("Scheda 2 pronta").contains("Scheda 3 pronta")
                .doesNotContain("Piano pronto").contains("/piani/proposta/schede?pronte=3");

        String nothing = TemplatePages.view("training/plan-proposal-wait :: polled", waiting(4, 3, false));
        assertThat(nothing).as("nothing new, nothing added").doesNotContain("pronta");

        String last = TemplatePages.view("training/plan-proposal-wait :: polled", waiting(4, 3, true));
        assertThat(last).contains("Piano pronto").doesNotContain("Scheda 3 pronta");
    }
}
