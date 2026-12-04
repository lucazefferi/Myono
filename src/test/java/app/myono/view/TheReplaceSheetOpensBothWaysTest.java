package app.myono.view;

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

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.PlanExerciseView;
import app.myono.dto.TrainingPlanView;
import app.myono.service.ExerciseCatalog;
import app.myono.service.GymCandidates;
import app.myono.service.TrainingPlanService;

/**
 * <b>«Sostituisci» si apre con lo script e senza</b> (05/10, lotto 4 del catalogo). Il comando c'è solo sotto un
 * esercizio collegato al catalogo; con lo script porta il foglio in {@code #trend-slot}, senza è un collegamento a
 * {@code ?sostituisci=} e il server manda il foglio aperto, con la X che è un collegamento e il parametro da togliere
 * dall'indirizzo - il patto dei fogli aperti dal server ({@code src/main/resources/CLAUDE.md}). Il controller è quello
 * vero, le pagine sono rese.
 */
class TheReplaceSheetOpensBothWaysTest {

    private static final GymCandidates CANDIDATES = new GymCandidates(new ExerciseCatalog(app.myono.TestJson.mapper()));
    private static final String SQUAT = "Barbell_Squat";

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static PlanExerciseView squat() {
        return new PlanExerciseView(UUID.randomUUID(), "Squat con bilanciere", null,
                List.of(GymPages.serie(1, "5", "100", 150)), SQUAT);
    }

    private static PlanExerciseView mine() {
        return new PlanExerciseView(UUID.randomUUID(), "Il mio circuito", null,
                List.of(GymPages.serie(1, "10", null, 60)), null);
    }

    private static TrainingPlanService.Swap swap() {
        return new TrainingPlanService.Swap("Squat con bilanciere", CANDIDATES.similarTo(SQUAT));
    }

    /**
     * Dal 04/12 (DA-FARE §120) la pagina è la bozza, e un esercizio si cambia con il catalogo della sua carta: «Sostituisci»
     * non c'è più sulla pagina. Il foglio dei simili, sotto, resta per una pagina aperta prima del rilascio (§120.1).
     */
    @Test
    @DisplayName("sulla bozza l'esercizio si cambia con il catalogo della carta, e «Sostituisci» non c'è")
    void theCommandIsUnderACatalogueExercise() {
        PlanExerciseView squat = squat();
        TrainingPlanView plan = GymPages.scheda("Gambe", squat, mine());
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));

        assertThat(page).doesNotContain("class=\"plan-read-replace\"").doesNotContain("/similar\"");
        String draft = TemplatePages.element(page, "id=\"palestra\"").replaceAll("(?s)<template.*?</template>", "");
        assertThat(draft.split("class=\"orb-x catalog-browse\"", -1)).as("i cursori in ogni carta").hasSize(3);
    }

    @Test
    @DisplayName("con lo script: il foglio del trend, chiuso, con le carte e l'invio")
    void withAScriptTheSheetComesIntoTheSlot() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        when(server.plans.swapsFor(GymPages.ATHLETE, plan, exercise)).thenReturn(Optional.of(swap()));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = server.controller.similar(plan, exercise, model);
        String sheet = TemplatePages.view(view, new HashMap<>(model));

        assertThat(view).isEqualTo("fragments/replace-exercise :: sheet");
        String tag = sheet.substring(sheet.indexOf("<dialog"), sheet.indexOf('>', sheet.indexOf("<dialog")) + 1);
        assertThat(tag).contains("data-trend-sheet").doesNotContainPattern("\\sopen(?=[\\s>=])")
                .doesNotContain("data-sheet-autoopen");
        assertThat(sheet).contains("action=\"/plans/" + plan + "/exercises/" + exercise + "/replace\"")
                .contains("data-trend-close")
                .contains("Lo stesso movimento.");
        assertThat(sheet.split("name=\"catalogId\"", -1)).hasSize(swap().options().size() + 1);
        swap().options().forEach(option -> assertThat(sheet).contains("value=\"" + option.id() + "\"")
                .contains(option.nameIt()));
    }

    @Test
    @DisplayName("senza script: ?sostituisci= manda il foglio aperto, con la X che torna alla scheda")
    void withoutAScriptThePageSendsItOpen() {
        GymPages.Server server = new GymPages.Server();
        PlanExerciseView squat = squat();
        TrainingPlanView plan = GymPages.scheda("Gambe", squat);
        when(server.plans.swapsFor(eq(GymPages.ATHLETE), eq(plan.id()), eq(squat.id())))
                .thenReturn(Optional.of(swap()));

        String page = GymPages.planPage(server.replacing(plan, squat.id()));

        String slot = page.substring(page.indexOf("id=\"trend-slot\""));
        String tag = slot.substring(slot.indexOf("<dialog"), slot.indexOf('>', slot.indexOf("<dialog")) + 1);
        assertThat(tag).contains("id=\"replace-" + squat.id() + "\"")
                .containsPattern("\\sopen(?=[\\s>=])")
                .contains("data-sheet-autoopen")
                .contains("data-sheet-autoopen-drop=\"sostituisci\"");
        assertThat(slot).contains("href=\"/plans/" + plan.id() + "\"").contains("data-sheet-close");
    }

    @Test
    @DisplayName("senza simili contati allo stesso modo: il foglio dice che non ce ne sono, e non ha l'invio")
    void noSimilarOneSaysSo() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        when(server.plans.swapsFor(GymPages.ATHLETE, plan, exercise))
                .thenReturn(Optional.of(new TrainingPlanService.Swap("Farmer's walk", List.of())));
        ExtendedModelMap model = new ExtendedModelMap();

        String sheet = TemplatePages.view(server.controller.similar(plan, exercise, model), new HashMap<>(model));

        assertThat(sheet).contains("Nessun altro esercizio di questo movimento si conta allo stesso modo.")
                .doesNotContain("name=\"catalogId\"").doesNotContain("checkin-submit")
                .doesNotContain("Lo stesso movimento.");
    }

    @Test
    @DisplayName("un esercizio senza simili, o di un'altra scheda, non apre niente")
    void nothingToSwapOpensNothing() {
        GymPages.Server server = new GymPages.Server();
        when(server.plans.swapsFor(any(), any(), any())).thenReturn(Optional.empty());
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(server.controller.similar(UUID.randomUUID(), UUID.randomUUID(), model))
                .isEqualTo("fragments/load-trend :: nothing");

        PlanExerciseView squat = squat();
        TrainingPlanView plan = GymPages.scheda("Gambe", squat);
        assertThat(server.replacing(plan, squat.id())).doesNotContainKey("swap");
    }

    @Test
    @DisplayName("l'invio torna alla scheda, con la riga di quello che è successo")
    void theSubmitGoesBackToTheCard() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        when(server.plans.replace(GymPages.ATHLETE, plan, exercise, "Goblet_Squat", "it")).thenReturn(true);

        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(server.controller.replace(plan, exercise, "Goblet_Squat", done)).isEqualTo("redirect:/plans/" + plan);
        assertThat(done.getFlashAttributes().get("savedKey")).isEqualTo("saved.exercise.replaced");

        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        server.controller.replace(plan, exercise, "Barbell_Bench_Press_-_Medium_Grip", refused);
        assertThat(refused.getFlashAttributes().get("builderError")).isEqualTo("plan.replace.error");
    }
}
