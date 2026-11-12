package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il peso target troppo basso, nella configurazione, dice il minimo con il suo numero (verifiche del taglio 10, D-1,
 * 27/09).
 *
 * <p><b>Prima</b> la frase usciva con il segnaposto: <i>«Il target è sotto un peso sicuro per la tua altezza (il
 * minimo è {0} kg).»</i> La chiave è quella di {@code /goals}, che le passa il minimo per l'altezza
 * ({@code minimumSafeWeightKg}, da {@code WeightGuardrail}); la configurazione la rendeva senza argomento, e il
 * controller non lo calcolava. Il difetto c'era già prima del taglio, ma è sulla strada dell'ingresso, ed era una
 * frase che non si poteva seguire: «troppo basso» senza il numero.
 */
class TheSetupSaysTheSafeWeightTest {

    @Test
    @DisplayName("25 kg come target a 168 cm: il rifiuto dice «il minimo è 52,3 kg», non «{0}»")
    void theRefusalNamesTheFloor() {
        OnboardingPages pages = new OnboardingPages();
        when(pages.users.updateGoals(any(), any(), any())).thenReturn("goals.error.targetWeightUnsafe");

        String page = LayoutPages.main(OnboardingPages.render(pages.post("/welcome/goals",
                "goals[0].goal", "WEIGHT_LOSS", "goals[0].selected", "true", "targetWeightKg", "25")));

        int at = page.indexOf("<div class=\"alert alert-error\"");
        assertThat(at).as("il rifiuto c'è").isNotNegative();
        String refusal = page.substring(at, page.indexOf("</div>", at));
        assertThat(refusal).contains("data-arrive-here").doesNotContain("{0}").contains("il minimo è 52,3 kg");
    }
}
