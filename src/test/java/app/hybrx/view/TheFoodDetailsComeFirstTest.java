package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 12/10, con la freccia da «Dettagli alimentazione» al titolo «Alimentazione»: <i>«Dettagli alimentazione spostalo
 * sotto al titolo»</i>. Dal 02/11 il titolo è la carta stessa (<i>«togli il titoletto [...] intestazione l'immagine che ora è
 * "dettagli alimentazione" ma col titolo Alimentazione»</i>), e «Dettagli alimentazione» è una tessera fra le barre e i due comandi.
 */
class TheFoodDetailsComeFirstTest {

    @Test
    @DisplayName("sulla home la carta «Alimentazione» apre la sezione; «Dettagli alimentazione» sta fra le barre e i due comandi")
    void theHeaderFirstTheDetailsLast() throws Exception {
        String page = new HomePages().render(Map.of());
        assertThat(page).as("nessun titoletto sopra").doesNotContain(">Alimentazione</h2>\n    <div id=\"nutrition\"");
        int header = page.indexOf("nutrition-details");
        assertThat(TemplatePages.element(page, "nutrition-details")).contains(">Alimentazione</h2>")
                .doesNotContain("<details");
        assertThat(header).isPositive()
                .as("prima delle calorie").isLessThan(page.indexOf("class=\"nutrition-head"))
                .as("prima delle barre").isLessThan(page.indexOf("class=\"macro-list\""));
        assertThat(page.indexOf("<details class=\"nutrition-fold\"")).as("i dettagli sopra i due comandi (Luca: «riportalo sopra i bottoni»)")
                .isGreaterThan(page.indexOf("class=\"macro-list\""))
                .isLessThan(page.indexOf("class=\"nutrition-actions\""));
    }
}
