package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import app.hybrx.model.OnboardingStep;

/**
 * Il benvenuto, il mock 40 (taglio 10, 27/09): tre righe con i titoli fissi, e sotto i nomi dei passi che questa
 * atleta farà davvero (T10-D7).
 *
 * <p>La regola è quella che il benvenuto aveva già scritta - «promising them one here would be a promise the walk
 * does not keep» - e il mock la rompeva in due punti (dal 31/10 i passi sono gli stessi per tutti): una riga «Scheda» per chi non alza pesi, e la settimana del
 * coach promessa anche dove non c'è un modello. Il mock mette tre righe; qui ognuna dice i suoi passi dal server.
 * La settimana del coach e il suo passo sono andati il 09/10 (L7): il benvenuto non la promette piu' a nessuno.
 */
class TheWelcomePromisesOnlyItsStepsTest {

    @Test
    @DisplayName("tutte e sette: tre righe, il piano nell'ultima, e nessuna settimana promessa")
    void everyStepHasItsRow() {
        String main = LayoutPages.main(new OnboardingPages().page(OnboardingStep.WELCOME));
        assertThat(main.split("class=\"record-tile body-row\"", -1).length - 1).isEqualTo(3);
        assertThat(main).contains("Chi sei, cosa alleni e quando").contains("Cosa vuoi ottenere").contains("Il resto, se vuoi")
                .contains("<span>Quando</span>").contains("<span>Piano</span>").doesNotContain("<span>Scheda</span>")
                .doesNotContain("<span>Settimana</span>")
                .doesNotContain("ti propone la tua prima settimana")
                .contains("Alla fine myono ti risponde con i tuoi numeri")
                .contains("«Tu» e «Allenamento»");
    }

    /** Ogni domanda ha la sua riga: una nuova senza riga sparirebbe dal benvenuto senza che niente lo dica. */
    @ParameterizedTest
    @EnumSource(OnboardingStep.class)
    @DisplayName("ogni domanda sta in una delle tre righe, e nient'altro ci sta")
    void everyQuestionHasARow(OnboardingStep step) {
        if (step.asksSomething()) {
            assertThat(step.welcomeRow()).isBetween(1, 3);
        } else {
            assertThat(step.welcomeRow()).isZero();
        }
    }
}
