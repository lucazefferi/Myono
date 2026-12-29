package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un rifiuto della configurazione si dice una volta, sotto il campo che l'ha causato, e dice di quale disciplina
 * (verifiche del taglio 10, D-7, 27/09).
 *
 * <p><b>Prima</b> «Cosa alleni?» con «99» nelle sedute di Corsa diceva la stessa frase due volte: in cima, senza
 * dire di quale disciplina - «Scrivi quante sedute a settimana con un numero intero, da 0 a 21.» - e sotto il
 * campo. La pagina arrivava su quella del campo; quella in cima era un doppione che non diceva dove guardare. Lo
 * stesso negli obiettivi, con il peso target illeggibile.
 */
class ARefusalIsSaidOnceTest {

    @Test
    @DisplayName("nessuna disciplina scelta: una frase sola, portata in vista")
    void theMissingDisciplineIsRefusedOnce() {
        String page = LayoutPages.main(OnboardingPages.render(new OnboardingPages().post("/welcome/sports",
                "level", "JUST_STARTED")));

        assertThat(page).containsOnlyOnce("data-arrive-here").containsOnlyOnce("class=\"alert alert-error\"")
                .doesNotContain("class=\"field-error\"");
    }
}
