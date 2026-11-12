package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


/**
 * Senza il modello, il monitor dice perché non si registra un pasto (taglio 6, D6, 26/09).
 *
 * <p><b>Prima.</b> Con la stima dei pasti non disponibile - nessun fornitore configurato, come sull'app
 * di prova - «Registra un pasto» spariva e nessuno diceva perché: i numeri e le barre, e nessun modo di
 * aggiungere un pasto né una parola. La frase è quella della stima non disponibile, corretta: diceva
 * «al momento», e l'unica strada che la dà è «nessun fornitore su questa installazione»
 * ({@code MealEstimateService}).
 *
 * <p>Dal ridisegno (taglio 6, 26/09) il monitor sta su {@code /diet}, e il posto della frase è quello del
 * comando che manca: sotto il titolo, dove c'è «Registra un pasto». Sulla home la porta perde il suo
 * {@code +} ({@code TheHomeHoldsTheMonitorTest}, dal 27/09 con il monitor intero sotto di lei).
 */
class TheMonitorSaysWhenMealsCannotBeEstimatedTest {

    @Test
    @DisplayName("niente modello: una riga che lo dice, al posto del comando e del foglio del pasto")
    void theMonitorSaysSo() {
        BodyPages.Diet server = new BodyPages.Diet();
        when(server.food.nutrition.isEstimateAvailable()).thenReturn(false);

        String page = BodyPages.render("diet/index", server.get(Map.of()).model());

        assertThat(page).doesNotContain("meal-new").doesNotContain("id=\"pasto\"")
                .contains("La stima dei pasti non è disponibile su questa installazione.");
    }

    @Test
    @DisplayName("con il modello, niente frase: il comando e il suo foglio")
    void withTheModelNothingIsSaid() {
        String page = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());

        assertThat(page).contains("meal-new").contains("id=\"pasto\"")
                .doesNotContain("non è disponibile su questa installazione");
    }
}
