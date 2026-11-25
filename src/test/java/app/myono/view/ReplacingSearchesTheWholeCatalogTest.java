package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.controller.TrainingPlanController;
import app.myono.dto.CatalogExercise;
import app.myono.repository.RecentTrainingRepository;
import app.myono.service.CatalogSheet;
import app.myono.service.ExerciseCatalog;
import app.myono.service.GymCandidates;
import app.myono.service.TrainingPlanService;

/**
 * <b>«Sostituisci» cerca fra tutti</b> (25/11, il mock D dei filtri, approvato con «Filtri adesso»): sotto ai simili il
 * catalogo con i filtri, solo gli esercizi contati allo stesso modo - le serie e i recuperi della carta restano giusti -
 * con la zona e il tipo dell'esercizio già scelti; e il server accetta proprio quelli, e nessun altro.
 */
class ReplacingSearchesTheWholeCatalogTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final GymCandidates CANDIDATES = new GymCandidates(CATALOG);
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Test
    @DisplayName("gli esercizi che possono prendere il posto: contati allo stesso modo, non ritirati, non lui")
    void theOnesCountedAlike() {
        CatalogExercise bench = CATALOG.find(BENCH).orElseThrow();
        List<CatalogExercise> alike = CANDIDATES.countedAlike(BENCH);
        assertThat(alike).isNotEmpty().allSatisfy(other -> {
            assertThat(other.dose()).isEqualTo(bench.dose());
            assertThat(other.retired()).isFalse();
            assertThat(other.id()).isNotEqualTo(BENCH);
        });
        assertThat(alike).extracting(CatalogExercise::id).containsAll(
                CANDIDATES.similarTo(BENCH).stream().map(CatalogExercise::id).toList());
        assertThat(CANDIDATES.canReplace(BENCH, "Barbell_Squat")).as("un altro schema, contato a ripetizioni").isTrue();
        assertThat(CANDIDATES.canReplace(BENCH, "Plank")).as("un plank si conta a secondi").isFalse();
        assertThat(CANDIDATES.canReplace(BENCH, BENCH)).isFalse();
        assertThat(CANDIDATES.canReplace("non-c-e", "Barbell_Squat")).isFalse();
    }

    @Test
    @DisplayName("il foglio: Simili, poi «O cerca fra tutti» con petto e multiarticolari già scelti, pallini dello stesso gruppo")
    void theSheetSearchesThemAll() {
        RecentTrainingRepository recent = mock(RecentTrainingRepository.class);
        when(recent.mostUsed(any(), any())).thenReturn(List.of());
        TrainingPlanService.Swap swap = new TrainingPlanService.Swap("Panca piana con bilanciere",
                CANDIDATES.similarTo(BENCH), BENCH);
        CatalogSheet.Sheet all = new CatalogSheet(CATALOG, recent, CANDIDATES).toReplace(UUID.randomUUID(), BENCH,
                swap.options());
        Map<String, Object> model = new HashMap<>();
        model.put("swap", new TrainingPlanController.SwapSheet(UUID.randomUUID(), UUID.randomUUID(), swap, "it", false,
                all));
        String sheet = TemplatePages.view("fragments/replace-exercise :: sheet", model);

        assertThat(sheet).contains(">Simili</p>").contains(">O cerca fra tutti</p>")
                .contains("Solo quelli contati a ripetizioni, come Panca piana con bilanciere: serie e recuperi restano giusti.")
                .doesNotContain("data-catalog-by-name");
        String filters = TemplatePages.element(sheet, "data-catalog-panel=\"zone\"");
        assertThat(TemplatePages.element(filters, "value=\"CHEST\"")).contains("checked");
        assertThat(TemplatePages.element(TemplatePages.element(sheet, "data-catalog-panel=\"kind\""),
                "value=\"COMPOUND\"")).contains("checked");
        String row = TemplatePages.element(sheet, "class=\"plan-create-choice-card catalog-row\"");
        assertThat(row).contains("type=\"radio\"").contains("name=\"catalogId\"");
        for (CatalogExercise similar : swap.options()) {
            assertThat(sheet.split("value=\"" + similar.id() + "\"", -1)).as("un simile una volta sola").hasSize(2);
        }
        assertThat(sheet).doesNotContain("value=\"Plank\"");
    }

    @Test
    @DisplayName("«per oggi» senza simili, con il catalogo: le cifre e il bottone ci sono, e la scelta parte")
    void todayWithoutSimilarStillChooses() {
        // Il sollevamento del sandbag è il solo trasporto contato a ripetizioni: nessun simile, il catalogo sì. Fino alla
        // revisione della PR #210 il foglio mostrava le righe di «O cerca fra tutti» senza il bottone che le manda.
        String sandbag = "Sandbag_Load";
        assertThat(CANDIDATES.similarTo(sandbag)).isEmpty();
        RecentTrainingRepository recent = mock(RecentTrainingRepository.class);
        when(recent.mostUsed(any(), any())).thenReturn(List.of());
        CatalogSheet.Sheet all = new CatalogSheet(CATALOG, recent, CANDIDATES).toReplace(UUID.randomUUID(), sandbag,
                List.of());
        app.myono.service.WorkoutSessionService.TodaySwap swap = new app.myono.service.WorkoutSessionService.TodaySwap(
                "Sollevamento del sandbag", null, 3, "8", (short) 90, List.of(), sandbag);
        Map<String, Object> model = new HashMap<>();
        model.put("todaySwap", new app.myono.controller.WorkoutSessionController.TodaySwapSheet(UUID.randomUUID(),
                UUID.randomUUID(), swap, "it", all));
        String sheet = TemplatePages.view("fragments/replace-exercise :: today", model);

        String first = sheet.substring(0, sheet.indexOf("replace-custom"));
        assertThat(first).contains(">O cerca fra tutti</p>").contains("name=\"catalogId\"")
                .contains(">Sostituisci per oggi</button>").contains("name=\"sets\"");
    }

    @Test
    @DisplayName("il servizio della scheda prende uno squat al posto della panca, e rifiuta il plank, contato a secondi")
    void theServiceTakesTheSameCount() {
        UUID athlete = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        app.myono.model.TrainingPlan plan = new app.myono.model.TrainingPlan(planId, athlete, "Spinta");
        app.myono.model.TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        bench.linkToCatalog(BENCH, app.myono.model.CatalogLinkedBy.CHOICE);
        bench.addSet(UUID.randomUUID(), "8", java.math.BigDecimal.TEN, (short) 90);
        app.myono.repository.TrainingPlanRepository plans = mock(app.myono.repository.TrainingPlanRepository.class);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(java.util.Optional.of(plan));
        TrainingPlanService service = new TrainingPlanService(plans, new app.myono.util.IdGenerator(),
                new app.myono.service.RestPeriod(), mock(org.springframework.context.ApplicationEventPublisher.class),
                app.myono.service.CatalogLinks.on(CATALOG), CANDIDATES, app.myono.service.CatalogLinks.NO_HISTORY,
                mock(app.myono.repository.MacroCycleDayRepository.class));

        assertThat(service.replace(athlete, planId, bench.getId(), "Plank", "it")).isFalse();
        assertThat(bench.getCatalogId()).isEqualTo(BENCH);
        assertThat(service.replace(athlete, planId, bench.getId(), "Barbell_Squat", "it")).isTrue();
        assertThat(bench.getCatalogId()).isEqualTo("Barbell_Squat");
        assertThat(bench.getName()).isEqualTo("Squat con bilanciere");
        assertThat(bench.getSets().get(0).getReps()).as("le serie restano").isEqualTo("8");
    }
}
