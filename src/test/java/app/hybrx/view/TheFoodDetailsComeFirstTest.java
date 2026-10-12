package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 12/10, con la freccia da «Dettagli alimentazione» al titolo «Alimentazione»: <i>«Dettagli alimentazione spostalo
 * sotto al titolo»</i>. Era l'ultima carta della sezione, sotto le cifre, le barre e i due comandi.
 */
class TheFoodDetailsComeFirstTest {

    @Test
    @DisplayName("sulla home «Dettagli alimentazione» viene subito dopo il titolo, prima delle calorie e delle barre")
    void detailsRightUnderTheHeading() throws Exception {
        String page = new HomePages().render(Map.of());

        int heading = page.indexOf(">Alimentazione</h2>");
        int details = page.indexOf("nutrition-details");
        assertThat(heading).isPositive();
        assertThat(details).as("dopo il titolo").isGreaterThan(heading)
                .as("prima delle calorie").isLessThan(page.indexOf("class=\"nutrition-head"))
                .as("prima delle barre").isLessThan(page.indexOf("class=\"macro-list\""))
                .as("prima di «Registra un pasto»").isLessThan(page.indexOf("class=\"nutrition-actions\""));
    }
}
