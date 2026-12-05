package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.TrainingPlanView;
import app.myono.service.GymPain;

/**
 * Il dolore, lotto 2, passo 4 (06/10): la pagina della scheda dice dove fa male e quali esercizi lo caricano, la home
 * lo dice nel giorno di palestra. Dove, l'ha deciso Luca sulle catture: <i>«non mi piacciono molto gli avvisi lì in
 * alto, nella seconda lo metterei sotto il tasto esegui, nella home [...] sopra il titolo in programma»</i>. I chili li
 * propone l'allenamento, e tutte e due le righe lo dicono.
 */
class ThePlanSaysWhereItHurtsTest {

    private static final GymPain.PlanUnderPain KNEE = new GymPain.PlanUnderPain("ginocchio, lato destro, 5 su 10",
            List.of("Squat", "Affondi"));

    private static final String PLAN_LINE = "Questa scheda carica dove ti fa male (ginocchio, lato destro, 5 su 10):"
            + " Squat, Affondi. Quando apri l&#39;allenamento, sopra ogni esercizio ti dico come alleggerirlo.";

    private static GymPages.Server withKnee(TrainingPlanView plan) {
        GymPages.Server server = new GymPages.Server();
        when(server.sessions.painOfPlan(eq(GymPages.ATHLETE), eq(plan.id()), any())).thenReturn(Optional.of(KNEE));
        return server;
    }

    @Test
    @DisplayName("sulla scheda: sotto «Esegui scheda», prima degli esercizi")
    void thePlanPageSaysItUnderRun() {
        TrainingPlanView plan = GymPages.forzaA();

        String page = GymPages.planPage(withKnee(plan).open(plan, null));

        assertThat(page).contains(PLAN_LINE);
        int line = page.indexOf("plan-pain");
        assertThat(line).as("sotto «Esegui»").isGreaterThan(page.indexOf("class=\"plan-run\""));
        assertThat(line).as("prima degli esercizi").isLessThan(page.indexOf("class=\"plan-create-exercise-card\""));
    }

    /** Dentro al frammento che i comandi ridisegnano: la risposta a un comando lo rilegge (builderReads). */
    @Test
    @DisplayName("e resta dopo un comando che ridisegna la scheda")
    void itSurvivesACommand() {
        TrainingPlanView plan = GymPages.forzaA();
        GymPages.Server server = withKnee(plan);
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.addExercise(GymPages.ATHLETE, plan.id())).thenReturn(Optional.empty());

        ExtendedModelMap model = new ExtendedModelMap();
        String view = server.controller.addExercise(plan.id(), null, null, "true", model, new RedirectAttributesModelMap(),
                new MockHttpServletResponse());

        assertThat(view).isEqualTo("fragments/plan-builder :: builder");
        assertThat(TemplatePages.view(view, new HashMap<>(model))).contains(PLAN_LINE);
    }

    @Test
    @DisplayName("senza un dolore che la scheda carica, niente riga")
    void noPainNoLine() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));

        assertThat(page).doesNotContain("plan-pain").doesNotContain("dove ti fa male");
    }

    @Test
    @DisplayName("sulla home: sopra il titolo «In programma», con il nome della scheda; senza dolore, niente")
    void theHomeSaysItAboveThePlanned() throws Exception {
        HomePages home = new HomePages();
        java.util.UUID plan = java.util.UUID.randomUUID();
        when(home.planned.gymToday(BodyPages.ATHLETE)).thenReturn(Optional.of(new app.myono.dto.PlannedSessionView(
                java.util.UUID.randomUUID(), app.myono.model.SportType.STRENGTH, BodyPages.NOW.today(), null, null,
                (short) 60, plan, "Gambe A", null, app.myono.model.PlannedStatus.PLANNED, null, null,
                app.myono.model.SessionKind.STRENGTH, null)));
        when(home.workouts.painOfPlan(eq(BodyPages.ATHLETE), eq(plan), any(), any())).thenReturn(Optional.of(KNEE));

        String page = home.render(Map.of());

        assertThat(page).contains("La scheda di oggi, «Gambe A», carica dove ti fa male (ginocchio, lato destro, 5 su"
                + " 10). Quando apri l&#39;allenamento ti dico come alleggerire gli esercizi che caricano la zona"
                + " (Squat, Affondi).");
        int line = page.indexOf("home-pain");
        // Sopra le carte in programma; il titolo «In programma» sopra cui stava non c'e' dal 02/11.
        assertThat(line).as("sopra le carte in programma").isPositive()
                .isLessThan(page.indexOf("id=\"sezione-programma\""));

        when(home.workouts.painOfPlan(any(), any(), any(), any())).thenReturn(Optional.empty());
        assertThat(home.render(Map.of())).doesNotContain("home-pain");
    }
}
