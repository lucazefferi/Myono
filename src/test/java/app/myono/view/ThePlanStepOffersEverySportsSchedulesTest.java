package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.EnumSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.OnboardingStep;
import app.myono.model.SportType;

/**
 * L'ultimo passo dell'ingresso (17/12): «Le tue schede» per ogni disciplina dichiarata, con il suo nome e la sua strada, il
 * calisthenics a chi fa palestra, «Altro» verso la disciplina scritta a mano, e «Continua» che non è un «salta».
 */
class ThePlanStepOffersEverySportsSchedulesTest {

    @Test
    @DisplayName("una riga per disciplina dichiarata, con il suo nome; il calisthenics e «Altro»; «Continua» verso il controllo del piano")
    void everyDeclaredSportHasItsRow() {
        OnboardingPages pages = new OnboardingPages();
        when(pages.onboarding.declaredSports(any()))
                .thenReturn(EnumSet.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH, SportType.HYROX));
        String schedules = TemplatePages.element(pages.page(OnboardingStep.PLAN), "id=\"schede\"");

        assertThat(schedules).contains(">Corsa<").contains(">Trail running<").contains(">Hyrox<")
                .contains(">Calisthenics<").doesNotContain("??")
                .contains("href=\"/plans/new?sport=RUNNING\"").contains("href=\"/plans/new?sport=OTHER\"")
                .contains("href=\"/plans/new?sport=HYROX\"")
                .contains("href=\"/plans/new?sport=STRENGTH&amp;luogo=calisthenics\"")
                .as("la palestra ha la sua sezione").doesNotContain("href=\"/plans/new?sport=STRENGTH\"");
        assertThat(pages.page(OnboardingStep.PLAN)).contains("action=\"/welcome/plan/avanti\"")
                .doesNotContain("action=\"/welcome/plan/skip\"");
    }
}
