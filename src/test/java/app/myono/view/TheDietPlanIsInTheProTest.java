package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.controller.DietPlanController;
import app.myono.controller.NutritionCardModel;
import app.myono.controller.PhotoIntake;
import app.myono.controller.PhotoUploadLimit;
import app.myono.model.PlanInForce;
import app.myono.service.DashboardCommentService;
import app.myono.service.DietPlanStore;
import app.myono.service.DietVisionService;
import app.myono.service.TestPlans;

/**
 * Il monitor del piano alimentare è da Pro in su (22/11, lotto 6; DECISIONI 2026-11-21 (6) «I piani»): il Gratuito non carica né
 * corregge un piano, e «Oggi mangi» non c'è. Il confine è il server - una richiesta scritta a mano si ferma con la frase,
 * prima di leggere una foto - e l'alimentazione a parole resta a tutti (un'altra pagina, che questa prova non tocca).
 */
class TheDietPlanIsInTheProTest {

    private final DietVisionService scanner = mock(DietVisionService.class);
    private final DietPlanStore store = mock(DietPlanStore.class);
    private final PhotoUploadLimit limit = mock(PhotoUploadLimit.class);
    private final PhotoIntake intake = mock(PhotoIntake.class);

    private DietPlanController on(PlanInForce plan) {
        DietPlanController controller = new DietPlanController(scanner, store, BodyPages.signedIn(), BodyPages.athlete(),
                mock(NutritionCardModel.class), mock(DashboardCommentService.class), limit, intake,
                mock(app.myono.service.TrashService.class));
        controller.setPlanFeatures(TestPlans.on(plan));
        return controller;
    }

    @Test
    @DisplayName("Gratuito: caricare e correggere un piano rifiutano con la frase del Pro, prima di leggere niente")
    void theFreePlanIsRefused() {
        DietPlanController free = on(PlanInForce.FREE);
        RedirectAttributesModelMap scanned = new RedirectAttributesModelMap();
        free.scan(List.of(new MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[] {1})), scanned,
                new MockHttpServletRequest(), new MockHttpServletResponse());
        RedirectAttributesModelMap edited = new RedirectAttributesModelMap();
        free.updateMeal(null, "MONDAY", 0, "Colazione", "", List.of("pane"), List.of("50 g"), edited);

        assertThat(scanned.getFlashAttributes().get("dietScanError")).isEqualTo("plan.feature.dietPlan");
        assertThat(edited.getFlashAttributes().get("dietMealError")).isEqualTo("plan.feature.dietPlan");
        verifyNoInteractions(scanner, limit, intake);
        verify(store, org.mockito.Mockito.never()).updateMeal(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                any(), any(), any(), any());
    }

    @Test
    @DisplayName("Gratuito: la pagina non ha «Oggi mangi» né il comando per caricare; da Pro in su sì, e la correzione si scrive")
    void thePageSaysWhatThePlanHas() {
        ExtendedModelMap free = new ExtendedModelMap();
        on(PlanInForce.FREE).plan(Map.of(), free);
        assertThat(free.getAttribute("dietPlanInThePlan")).isEqualTo(false);
        assertThat(free.getAttribute("dietToday")).isNull();
        assertThat(free.getAttribute("dietScanAvailable")).isEqualTo(false);

        for (PlanInForce plan : TestPlans.FROM_PRO) {
            ExtendedModelMap paid = new ExtendedModelMap();
            on(plan).plan(Map.of(), paid);
            assertThat(paid.getAttribute("dietPlanInThePlan")).as("%s", plan).isEqualTo(true);
            on(plan).updateMeal(null, "MONDAY", 0, "Colazione", "", List.of("pane"), List.of("50 g"),
                    new RedirectAttributesModelMap());
        }
        verify(store, org.mockito.Mockito.times(TestPlans.FROM_PRO.size())).updateMeal(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any());
    }

    /**
     * La pagina resa per il Gratuito: la frase del Pro con il collegamento a «I piani» al posto di «Fotografa o carica il
     * piano», e al posto di «Come sto andando finora?», che chiama il modello. Il modello porta {@code planFeatures} come lo
     * mette {@code PlanFeaturesAdvice}, che una prova senza contesto non ha.
     */
    @Test
    @DisplayName("Gratuito: /diet dice il piano che serve, con il collegamento, al posto del caricamento e del parere del coach")
    void theFreePageSaysWhichPlan() {
        BodyPages.Diet diet = new BodyPages.Diet();
        Map<String, Object> model = new java.util.HashMap<>(diet.plan(Map.of()).model());
        model.put("dietPlanInThePlan", false);
        model.put("dietScanAvailable", false);
        model.put("planFeatures", TestPlans.on(PlanInForce.FREE).of(BodyPages.ATHLETE));

        String page = BodyPages.render("diet/plan", model);

        String professional = TemplatePages.element(page, "class=\"card diet-professional\"");
        assertThat(professional).contains("Caricare il piano alimentare e seguirlo giorno per giorno è nel piano Pro.")
                .contains("href=\"/abbonamento\"").doesNotContain("diet-scan-open");
        // Il parere del coach sta sul monitor (/diet); il piano, dal 22/11, nella sua pagina (/diet/piano).
        Map<String, Object> monitor = new java.util.HashMap<>(diet.get(Map.of()).model());
        monitor.put("planFeatures", TestPlans.on(PlanInForce.FREE).of(BodyPages.ATHLETE));
        String ask = TemplatePages.element(BodyPages.render("diet/index", monitor), "class=\"nutrition-ask\"");
        assertThat(ask).contains("I commenti del coach scritti su misura per te sono nel piano Pro.")
                .doesNotContain("/dashboard/comment/nutrition");
    }
}
