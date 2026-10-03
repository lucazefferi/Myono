package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un rifiuto della configurazione si dice una volta, sotto il campo che l'ha causato, e dice di quale disciplina
 * (verifiche del taglio 10, D-7, 27/09).
 *
 * <p><b>Prima</b> «La tua settimana tipo» con «99» nelle sedute di Corsa diceva la stessa frase due volte: in cima, senza
 * dire di quale disciplina - «Scrivi quante sedute a settimana con un numero intero, da 0 a 21.» - e sotto il
 * campo. La pagina arrivava su quella del campo; quella in cima era un doppione che non diceva dove guardare. Lo
 * stesso negli obiettivi, con il peso target illeggibile.
 */
class ARefusalIsSaidOnceTest {

    @Test
    @DisplayName("99 sedute su Corsa: una frase sola, sotto il campo, con «Corsa»")
    void theSessionsAreRefusedOnce() {
        String page = LayoutPages.main(OnboardingPages.render(new OnboardingPages().post("/welcome/sports",
                "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].weeklySessions", "99")));

        assertThat(page.split("Scrivi quante sedute a settimana", -1).length - 1).as("la frase, una volta").isEqualTo(1);
        assertThat(page).doesNotContain("class=\"alert alert-error\"");
        int at = page.indexOf("Scrivi quante sedute a settimana");
        String sentence = page.substring(page.lastIndexOf("<p class=\"field-error\"", at), page.indexOf("</p>", at));
        assertThat(sentence).contains("data-arrive-here").contains("Corsa");
    }

    @Test
    @DisplayName("il peso target illeggibile: una frase sola, sotto il campo")
    void theTargetWeightIsRefusedOnce() {
        String page = LayoutPages.main(OnboardingPages.render(new OnboardingPages().post("/welcome/goals",
                "targetWeightKg", "70,5kg")));

        assertThat(page).doesNotContain("class=\"alert alert-error\"");
        assertThat(page).containsOnlyOnce("<p class=\"field-error\" data-arrive-here");
    }
}
