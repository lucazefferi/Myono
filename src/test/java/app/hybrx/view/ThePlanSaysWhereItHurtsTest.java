package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.hybrx.dto.TrainingPlanView;
import app.hybrx.service.GymPain;

/**
 * Il dolore, lotto 2, passo 4 (06/10): la pagina della scheda dice dove fa male e quali esercizi lo caricano, in
 * cima e fuori dal frammento che i comandi ridisegnano; la home lo dice nel giorno di palestra. I chili li propone
 * l'allenamento, e tutte e due le righe lo dicono.
 */
class ThePlanSaysWhereItHurtsTest {

    private static final GymPain.PlanUnderPain KNEE = new GymPain.PlanUnderPain("ginocchio, lato destro, 5 su 10",
            List.of("Squat", "Affondi"));

    @Test
    @DisplayName("con un dolore che la scheda carica: la riga in cima, prima del titolo e fuori dal builder")
    void thePlanPageSaysIt() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        when(server.sessions.painOfPlan(eq(GymPages.ATHLETE), eq(plan.id()), any())).thenReturn(Optional.of(KNEE));

        String page = GymPages.planPage(server.open(plan, null));

        assertThat(page).contains("Questa scheda carica dove ti fa male (ginocchio, lato destro, 5 su 10): Squat,"
                + " Affondi. Quando apri l&#39;allenamento, sopra ogni esercizio ti dico come alleggerirlo.");
        assertThat(page.indexOf("plan-pain")).as("prima del builder, che i comandi ridisegnano")
                .isPositive().isLessThan(page.indexOf("id=\"plan-builder\""));
    }

    @Test
    @DisplayName("senza un dolore che la scheda carica, niente riga")
    void noPainNoLine() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));

        assertThat(page).doesNotContain("plan-pain").doesNotContain("dove ti fa male");
    }

    @Test
    @DisplayName("l'avviso della home si legge intero, con l'apostrofo, nelle due lingue")
    void theHomeBannerReads() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        Object[] args = {"Gambe A", KNEE.where(), KNEE.fewNames()};

        assertThat(messages.getMessage("dashboard.painGym", args, Locale.ITALIAN)).isEqualTo("La scheda di oggi,"
                + " «Gambe A», carica dove ti fa male (ginocchio, lato destro, 5 su 10). Quando apri l'allenamento ti"
                + " dico come alleggerire gli esercizi che caricano la zona (Squat, Affondi).");
        assertThat(messages.getMessage("dashboard.painGym", args, Locale.ENGLISH)).startsWith("Today's plan, “Gambe A”");
    }
}
