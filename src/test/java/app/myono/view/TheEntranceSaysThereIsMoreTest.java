package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import app.myono.model.OnboardingStep;

/**
 * «Scorri: c'è altro sotto» nell'ingresso (04/12, il mock approvato dei moduli a passi): nei passi lunghi la pastiglia sta subito
 * prima di «Avanti», col segno della fine del passo, così lo script sa quando sotto c'è ancora qualcosa.
 */
class TheEntranceSaysThereIsMoreTest {

    @ParameterizedTest
    @EnumSource(value = OnboardingStep.class, names = {"BODY", "SPORTS", "GOALS"})
    @DisplayName("i passi lunghi dell'ingresso hanno la pastiglia prima di «Avanti»")
    void theLongStepsSayThereIsMore(OnboardingStep step) {
        String page = new OnboardingPages().page(step);
        int pill = page.indexOf("data-more-below");
        assertThat(pill).as(step.name()).isPositive().isLessThan(page.indexOf("onboarding-go"));
        assertThat(page).contains("data-more-end");
    }
}
