package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Valuta questo allenamento» è un bottone con la stella AI, non una tessera (Luca, 02/12: <i>«Box valutazione allenamento fallo
 * diventare bottone con simbolo AI»</i>): sotto alle caselle dei numeri dell'ultima sessione la tessera si leggeva come un'altra
 * casella. Il bottone del cibo resta la sua tessera, accanto a «Registra un pasto».
 */
class TheWorkoutIsAssessedByAButtonTest {

    private static String ask(String box) {
        Map<String, Object> model = new HashMap<>();
        return TemplatePages.view("fragments/box-comment :: askFor(boxName='" + box + "')", model);
    }

    @Test
    @DisplayName("l'ultimo allenamento: un bottone della casa, con la stella AI e la sua frase")
    void theLastSessionHasAButton() {
        String page = ask("LAST_SESSION");
        assertThat(page).containsPattern("<button class=\"btn btn-secondary box-ask-button\" type=\"submit\">")
                .doesNotContain("box-ask-tile")
                .contains("box-ask-icon").contains("M12 3l1.6 4.4")
                .contains("Valuta questo allenamento");
    }

    @Test
    @DisplayName("il cibo resta la tessera")
    void theFoodKeepsItsTile() {
        assertThat(ask("NUTRITION")).contains("class=\"box-ask-tile\"").doesNotContain("box-ask-button");
    }
}
