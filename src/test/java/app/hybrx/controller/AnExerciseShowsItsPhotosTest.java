package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.service.ExerciseCatalog;
import app.hybrx.service.GymCandidates;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.view.GymPages;
import app.hybrx.view.TemplatePages;

/**
 * La miniatura di un esercizio (26/10). Luca: «Vorrei mettere anche le img?», poi la miniatura «sia durante allenamento
 * sia nella scheda e sia in sostituisci», «se cliccata si deve espandere», e al posto del «numeretto piccolo»
 * «Esercizio 1» sopra al nome.
 *
 * <p>Le pagine rese davvero, con il catalogo che {@code ExercisePhotosAdvice} mette in ogni pagina: la miniatura con
 * le due foto piccole e i dati del foglio, il manubrio dove le foto non ci sono, e il foglio nella pagina che la
 * miniatura nomina - un legame fra due file si prova sui due lati.
 */
class AnExerciseShowsItsPhotosTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.hybrx.TestJson.mapper());
    private static final String SQUAT = "Barbell_Squat";

    private static PlanExerciseView squat() {
        return new PlanExerciseView(UUID.randomUUID(), "Squat con bilanciere", null,
                List.of(GymPages.serie(1, "5", "100", 150)), SQUAT);
    }

    private static PlanExerciseView mine() {
        return new PlanExerciseView(UUID.randomUUID(), "Il mio circuito", null,
                List.of(GymPages.serie(1, "10", null, 60)), null);
    }

    /** La miniatura di una carta: il collegamento con le foto, o il quadrato con il manubrio. */
    private static String thumb(String card) {
        String photos = TemplatePages.element(card, "class=\"exercise-thumb has-photos\"");
        return photos.isEmpty() ? TemplatePages.element(card, "class=\"exercise-thumb\"") : photos;
    }

    private static void hasTheSquatPhotos(String thumb) {
        assertThat(thumb).startsWith("<a class=\"exercise-thumb has-photos\"")
                .contains("data-sheet-open=\"exercise-photo\"")
                .contains("src=\"/img/esercizi/mini/" + SQUAT + "-0.webp\"")
                .contains("src=\"/img/esercizi/mini/" + SQUAT + "-1.webp\"")
                .contains("data-photo-start=\"/img/esercizi/" + SQUAT + "-0.webp\"")
                .contains("data-photo-end=\"/img/esercizi/" + SQUAT + "-1.webp\"")
                .contains("data-photo-name=\"Squat con bilanciere\"")
                .contains("data-photo-cue=\"" + CATALOG.find(SQUAT).orElseThrow().cueIt() + "\"")
                .contains("aria-label=\"Come si esegue Squat con bilanciere: foto\"");
    }

    private static void hasTheDumbbell(String thumb) {
        assertThat(thumb).startsWith("<span class=\"exercise-thumb\" aria-hidden=\"true\">")
                .contains("ico-training").doesNotContain("<img").doesNotContain("data-sheet-open");
    }

    /** Il foglio delle foto, una volta nella pagina, con i ganci che app.js riempie. */
    private static void hasThePhotoSheet(String page) {
        assertThat(page.split("id=\"exercise-photo\"", -1)).as("un foglio per pagina").hasSize(2);
        String sheet = TemplatePages.element(page, "id=\"exercise-photo\"");
        assertThat(sheet).startsWith("<dialog").contains("checkin-dialog").contains("data-sheet-close")
                .contains("<h2 data-photo-name>").contains("data-photo-cue")
                .contains("data-photo-start").contains("data-photo-end")
                .contains(">Partenza<").contains(">Arrivo<").contains(">Come si esegue<");
    }

    @Test
    @DisplayName("sulla scheda: la miniatura al posto del numero, «Esercizio 1» sopra al nome, il foglio nella pagina")
    void thePlanCardHasItsPhotos() {
        PlanExerciseView squat = squat();
        PlanExerciseView mine = mine();
        TrainingPlanView plan = GymPages.scheda("Gambe", squat, mine);
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));

        String first = TemplatePages.element(page, "id=\"exercise-" + squat.id() + "\"");
        hasTheSquatPhotos(thumb(first));
        assertThat(first).contains("<span class=\"exercise-order\" aria-hidden=\"true\">Esercizio 1</span>")
                .doesNotContain("session-exercise-n");
        assertThat(first.indexOf("exercise-thumb")).isLessThan(first.indexOf("exercise-order"));

        String second = TemplatePages.element(page, "id=\"exercise-" + mine.id() + "\"");
        hasTheDumbbell(thumb(second));
        assertThat(second).contains(">Esercizio 2</span>");

        hasThePhotoSheet(page);
    }

    @Test
    @DisplayName("in «Sostituisci» ogni alternativa ha la sua miniatura, al posto del manubrio")
    void everyAlternativeHasItsPhotos() {
        GymPages.Server server = new GymPages.Server();
        PlanExerciseView squat = squat();
        TrainingPlanView plan = GymPages.scheda("Gambe", squat);
        List<app.hybrx.dto.CatalogExercise> similar = new GymCandidates(CATALOG).similarTo(SQUAT);
        when(server.plans.swapsFor(eq(GymPages.ATHLETE), eq(plan.id()), eq(squat.id())))
                .thenReturn(Optional.of(new TrainingPlanService.Swap("Squat con bilanciere", similar)));

        String page = GymPages.planPage(server.replacing(plan, squat.id()));
        String options = TemplatePages.element(page, "class=\"plan-create-choice replace-options\"");

        assertThat(similar).isNotEmpty();
        for (app.hybrx.dto.CatalogExercise option : similar) {
            String card = TemplatePages.element(options, "value=\"" + option.id() + "\"");
            String label = options.substring(options.lastIndexOf("<label", options.indexOf("value=\"" + option.id())));
            label = TemplatePages.whole(label, 0);
            assertThat(card).as(option.id()).isNotEmpty();
            if (option.hasPhotos()) {
                assertThat(thumb(label)).as(option.id()).startsWith("<a class=\"exercise-thumb has-photos\"")
                        .contains("src=\"/img/esercizi/mini/" + option.id() + "-0.webp\"");
            } else {
                hasTheDumbbell(thumb(label));
            }
        }
        assertThat(options).doesNotContain("plan-create-choice-ico");
        hasThePhotoSheet(page);
    }

    @Test
    @DisplayName("nell'allenamento: la miniatura nella testa, anche sulla carta scambiata da una spunta")
    void theWorkoutCardHasItsPhotos() {
        WorkoutExerciseLogView squat = new WorkoutExerciseLogView(UUID.randomUUID(), "Squat con bilanciere", null,
                null, false, null, false, List.of(TrackerPages.serie("5", "100", false)), false, null, false, false,
                SQUAT);
        WorkoutExerciseLogView mine = TrackerPages.esercizio("Il mio circuito",
                List.of(TrackerPages.serie("10", null, false)));
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Gambe",
                Instant.parse("2026-10-26T09:00:00Z"), null, null, null, List.of(mine, squat), null);
        TrackerPages pages = new TrackerPages().with(workout);

        String page = pages.open(workout.id()).page();
        String head = TemplatePages.element(TemplatePages.element(page, "id=\"session-exercise-" + squat.id() + "\""),
                "<summary");
        hasTheSquatPhotos(thumb(head));
        assertThat(TemplatePages.element(head, "<h3")).contains(">Esercizio 2</span>");
        hasTheDumbbell(thumb(TemplatePages.element(page, "id=\"session-exercise-" + mine.id() + "\"")));
        hasThePhotoSheet(page);

        String swapped = pages.save(workout.id(), squat.id(), squat.sets().get(0).id(), java.util.Map.of(), true)
                .html();
        hasTheSquatPhotos(thumb(swapped));
    }

    @Test
    @DisplayName("le foto si alternano ogni secondo, e con «riduci movimento» stanno ferme")
    void thePhotosMoveUnlessAskedNotTo() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".exercise-thumb img + img,\n.exercise-zoom-end img { animation: exercise-flip 2s linear infinite; }")
                .containsPattern("@keyframes exercise-flip \\{\\s*0%, 50% \\{ opacity: 0; \\}\\s*50\\.01%, 100% \\{ opacity: 1; \\}")
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.exercise-thumb img \\+ img \\{ animation: none; opacity: 0; \\}");
    }

    @Test
    @DisplayName("app.js riempie il foglio dalla miniatura toccata, prima che il foglio si apra")
    void theSheetIsFilledFromTheThumb() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int fill = js.indexOf("event.target.closest('a[data-photo-start]')");
        assertThat(fill).as("il modulo della foto").isNotNegative();
        String module = js.substring(fill, js.indexOf("}, true);", fill));
        assertThat(module).contains("querySelector('[data-photo-name]').textContent")
                .contains("querySelector('[data-photo-cue]').textContent")
                .contains("querySelector('img[data-photo-start]').src")
                .contains("querySelector('img[data-photo-end]').src");
        assertThat(fill).as("in cattura, e prima dell'apri di casa").isLessThan(js.indexOf("closest('[data-sheet-open]')"));
    }
}
