package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.service.ExerciseCatalog;
import app.hybrx.service.TrainingPlanService;

/**
 * <b>«Collega al catalogo» e «collegato a · cambia»</b> (05/10, lotto 5). Sotto un esercizio libero la riga che lo
 * collega; sotto uno collegato che porta un nome suo, piccolo, a quale esercizio è collegato e «cambia». Il foglio con
 * lo script arriva in {@code #trend-slot}, senza la pagina lo manda aperto con {@code ?collega=}; «Scollega» c'è solo
 * quando è collegato. Il controller è quello vero, le pagine sono rese.
 */
class TheLinkSheetOpensBothWaysTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(new ObjectMapper());
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static PlanExerciseView free() {
        return new PlanExerciseView(UUID.randomUUID(), "Panca personal", null,
                List.of(GymPages.serie(1, "8", null, 90)), null);
    }

    private static PlanExerciseView linked() {
        return new PlanExerciseView(UUID.randomUUID(), "Panca mia", null,
                List.of(GymPages.serie(1, "8", null, 90)), BENCH);
    }

    private static TrainingPlanService.LinkChoice choice(String current) {
        return new TrainingPlanService.LinkChoice("Panca personal", current, CATALOG.nearest("Panca personal", 6));
    }

    @Test
    @DisplayName("sotto il libero la riga che lo collega; sotto il collegato con un nome suo «collegato a · cambia»")
    void theRowsSayWhatTheyAre() {
        PlanExerciseView free = free();
        PlanExerciseView linked = linked();
        TrainingPlanView plan = GymPages.scheda("Spinta", free, linked);
        GymPages.Server server = new GymPages.Server();
        when(server.plans.linkLabels(any(), eq("it"))).thenReturn(Map.of(linked.id(), "Panca piana con bilanciere"));

        String page = GymPages.planPage(server.open(plan, null));

        assertThat(page.split("plan-read-connect", -1)).as("una sola: il collegato ha «Sostituisci»").hasSize(2);
        assertThat(page).contains("href=\"/plans/" + plan.id() + "?collega=" + free.id() + "#link-" + free.id() + "\"")
                .contains("hx-get=\"/plans/" + plan.id() + "/exercises/" + free.id() + "/link\"")
                .contains("collegato a: Panca piana con bilanciere")
                .contains("href=\"/plans/" + plan.id() + "?collega=" + linked.id() + "#link-" + linked.id() + "\"");
    }

    /** Lo scambio HTMX di «Aggiungi esercizio» rende il costruttore da solo: «collegato a» spariva (scan, 05/10). */
    @Test
    @DisplayName("dopo «Aggiungi esercizio» con lo script, «collegato a» c'è ancora")
    void theLabelSurvivesAnHtmxSwap() {
        PlanExerciseView linked = linked();
        TrainingPlanView plan = GymPages.scheda("Spinta", linked);
        GymPages.Server server = new GymPages.Server();
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.addExercise(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(UUID.randomUUID()));
        when(server.plans.linkLabels(any(), eq("it"))).thenReturn(Map.of(linked.id(), "Panca piana con bilanciere"));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = server.controller.addExercise(plan.id(), new app.hybrx.dto.PlanSaveForm(), "true", model,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletResponse());

        assertThat(TemplatePages.view(view, new HashMap<>(model))).contains("collegato a: Panca piana con bilanciere");
    }

    @Test
    @DisplayName("con lo script: le carte dei più vicini e il comando in fondo, e niente «Scollega» per un libero")
    void withAScriptTheSheetComesIntoTheSlot() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        when(server.plans.linkChoice(GymPages.ATHLETE, plan, exercise)).thenReturn(Optional.of(choice(null)));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = server.controller.linkSheet(plan, exercise, model);
        String sheet = TemplatePages.view(view, new HashMap<>(model));

        assertThat(view).isEqualTo("fragments/link-exercise :: sheet");
        assertThat(sheet).contains("data-trend-sheet").contains("data-trend-close")
                .contains("action=\"/plans/" + plan + "/exercises/" + exercise + "/link\"")
                .contains("form=\"link-form-" + exercise + "\"")
                .contains("Panca piana con bilanciere")
                .doesNotContain("/unlink\"");
    }

    @Test
    @DisplayName("senza script: ?collega= manda il foglio aperto, e un collegato ha «Scollega»")
    void withoutAScriptThePageSendsItOpen() {
        GymPages.Server server = new GymPages.Server();
        PlanExerciseView linked = linked();
        TrainingPlanView plan = GymPages.scheda("Spinta", linked);
        when(server.plans.linkChoice(GymPages.ATHLETE, plan.id(), linked.id())).thenReturn(Optional.of(choice(BENCH)));

        String page = GymPages.planPage(server.linking(plan, linked.id()));

        String slot = page.substring(page.indexOf("id=\"trend-slot\""));
        String tag = slot.substring(slot.indexOf("<dialog"), slot.indexOf('>', slot.indexOf("<dialog")) + 1);
        assertThat(tag).contains("id=\"link-" + linked.id() + "\"").containsPattern("\\sopen(?=[\\s>=])")
                .contains("data-sheet-autoopen-drop=\"collega\"");
        assertThat(slot).contains("action=\"/plans/" + plan.id() + "/exercises/" + linked.id() + "/unlink\"")
                .contains("Scollega: nessuno di questi");
    }

    @Test
    @DisplayName("gli invii tornano alla scheda con la riga di quello che è successo")
    void theSubmitsGoBack() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        when(server.plans.linkTo(GymPages.ATHLETE, plan, exercise, BENCH)).thenReturn(true);
        when(server.plans.unlink(GymPages.ATHLETE, plan, exercise)).thenReturn(true);

        RedirectAttributesModelMap linked = new RedirectAttributesModelMap();
        assertThat(server.controller.link(plan, exercise, BENCH, linked)).isEqualTo("redirect:/plans/" + plan);
        assertThat(linked.getFlashAttributes().get("savedKey")).isEqualTo("saved.exercise.linked");

        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        server.controller.link(plan, exercise, "Non_Esiste", refused);
        assertThat(refused.getFlashAttributes().get("builderError")).isEqualTo("plan.link.error");

        RedirectAttributesModelMap unlinked = new RedirectAttributesModelMap();
        server.controller.unlink(plan, exercise, unlinked);
        assertThat(unlinked.getFlashAttributes().get("savedKey")).isEqualTo("saved.exercise.unlinked");
    }
}
