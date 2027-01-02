package app.myono.view;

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
    @DisplayName("sulla home la carta «Alimentazione» apre la sezione; «Dettagli alimentazione» sta sotto i due comandi")
    void theHeaderFirstTheDetailsLast() throws Exception {
        String page = new HomePages().render(Map.of());
        assertThat(page).as("nessun titoletto sopra").doesNotContain(">Alimentazione</h2>\n    <div id=\"nutrition\"");
        int header = page.indexOf("nutrition-details");
        assertThat(TemplatePages.element(page, "nutrition-details")).contains(">Alimentazione</h2>")
                .doesNotContain("<details");
        assertThat(header).isPositive()
                .as("prima delle calorie").isLessThan(page.indexOf("class=\"nutrition-head"))
                .as("prima degli anelli").isLessThan(page.indexOf("class=\"macro-rings\""));
        // Dal 01/12 sotto i due comandi, come nel mock approvato (Luca: «I bottoni portalo sopra e dettagli alimentazione
        // portalo sotto»); dal 02/11 stavano sopra («riportalo sopra i bottoni»). Dal 07/12 fra i comandi, accanto a «Come
        // sto andando?» e sotto la casella del pasto (Luca: «"dettagli alimentazione" che prende il posto di "registra un
        // pasto" di prima»). Since 01/01 the first of the two, on the left (Davide: «Inverti questi due»).
        String actions = TemplatePages.element(page, "<div class=\"nutrition-actions\"");
        assertThat(actions.indexOf("<details class=\"nutrition-fold\"")).as("i dettagli fra i comandi, prima della domanda").isPositive()
                .isLessThan(actions.indexOf("class=\"nutrition-ask\""));
        // Since 29/12 the box of the meal closes the view that ends above the bar, and the commands come after it.
        String view = TemplatePages.element(page, "<div class=\"nutrition-frame\"");
        assertThat(view.indexOf("<div class=\"meal-log\" id=\"pasto\"")).as("la casella sotto gli anelli, nella stessa inquadratura")
                .isGreaterThan(view.indexOf("class=\"macro-rings\""));
        assertThat(page.indexOf("class=\"nutrition-actions\"")).as("i comandi sotto la casella del pasto")
                .isGreaterThan(page.indexOf(view) + view.length() - 1);
    }
}
