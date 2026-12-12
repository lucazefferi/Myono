package app.myono.controller;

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

import app.myono.dto.PlanExerciseView;
import app.myono.dto.TrainingPlanView;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.service.ExerciseCatalog;
import app.myono.service.GymCandidates;
import app.myono.service.TrainingPlanService;
import app.myono.view.GymPages;
import app.myono.view.TemplatePages;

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

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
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

    /** Le immagini dello squat dove il catalogo le mette: dal 24/11 il disegno, nella cartella dei disegni. */
    private static void hasTheSquatPhotos(String thumb) {
        app.myono.dto.CatalogExercise squat = CATALOG.find(SQUAT).orElseThrow();
        assertThat(squat.thumbnail(0)).startsWith("/img/esercizi/disegni/mini/");
        assertThat(thumb).startsWith("<a class=\"exercise-thumb has-photos\"")
                .contains("data-sheet-open=\"exercise-photo\"")
                .contains("src=\"" + squat.thumbnail(0) + "\"")
                .contains("src=\"" + squat.thumbnail(1) + "\"")
                .contains("data-photo-start=\"" + squat.picture(0) + "\"")
                .contains("data-photo-end=\"" + squat.picture(1) + "\"")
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

    /** Dal 04/12 (DA-FARE §120) le carte della scheda salvata sono quelle della creazione: la miniatura sta nella riga. */
    @Test
    @DisplayName("sulla scheda: la miniatura nella riga di ogni carta, il foglio nella pagina")
    void thePlanCardHasItsPhotos() {
        PlanExerciseView squat = squat();
        PlanExerciseView mine = mine();
        TrainingPlanView plan = GymPages.scheda("Gambe", squat, mine);
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));
        String[] cards = TemplatePages.element(page, "id=\"palestra\"").replaceAll("(?s)<template.*?</template>", "")
                .split("<details class=\"plan-create-exercise-card\"", -1);
        assertThat(cards).hasSize(3);

        String first = TemplatePages.element(cards[1], "class=\"plan-create-exercise-summary");
        hasTheSquatPhotos(thumb(first));
        assertThat(first.indexOf("exercise-thumb")).as("prima del nome").isLessThan(first.indexOf("Squat con bilanciere"));
        hasTheDumbbell(thumb(TemplatePages.element(cards[2], "class=\"plan-create-exercise-summary")));

        hasThePhotoSheet(page);
    }

    @Test
    @DisplayName("in «Sostituisci» ogni alternativa ha la sua miniatura, al posto del manubrio")
    void everyAlternativeHasItsPhotos() {
        GymPages.Server server = new GymPages.Server();
        PlanExerciseView squat = squat();
        TrainingPlanView plan = GymPages.scheda("Gambe", squat);
        List<app.myono.dto.CatalogExercise> similar = new GymCandidates(CATALOG).similarTo(SQUAT);
        when(server.plans.swapsFor(eq(GymPages.ATHLETE), eq(plan.id()), eq(squat.id())))
                .thenReturn(Optional.of(new TrainingPlanService.Swap("Squat con bilanciere", similar)));

        String page = GymPages.planPage(server.replacing(plan, squat.id()));
        String options = TemplatePages.element(page, "class=\"plan-create-choice replace-options\"");

        assertThat(similar).isNotEmpty();
        for (app.myono.dto.CatalogExercise option : similar) {
            String card = TemplatePages.element(options, "value=\"" + option.id() + "\"");
            String label = options.substring(options.lastIndexOf("<label", options.indexOf("value=\"" + option.id())));
            label = TemplatePages.whole(label, 0);
            assertThat(card).as(option.id()).isNotEmpty();
            if (option.hasPhotos()) {
                assertThat(thumb(label)).as(option.id()).startsWith("<a class=\"exercise-thumb has-photos\"")
                        .contains("src=\"" + option.thumbnail(0) + "\"");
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
                false, null, false, List.of(TrackerPages.serie("5", "100", false)), false, null, false, false,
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
    @DisplayName("le foto sfumano una nell'altra, senza scatto, e con «riduci movimento» stanno ferme")
    void thePhotosMoveUnlessAskedNotTo() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".exercise-thumb img + img,\n.exercise-zoom-end img { animation: exercise-flip 2.4s ease-in-out infinite; }")
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.exercise-thumb img \\+ img \\{ animation: none; opacity: 0; \\}");
        // Il passaggio dura, e non e' uno scatto (Luca, 26/10: «lo stacco tra inizio e fine è troppo netto deve essere piu'
        // fluido»): fra l'ultimo fotogramma spento e il primo acceso passa almeno un quinto del giro, mezzo secondo.
        for (String frames : List.of("exercise-flip", "exercise-lit")) {
            int at = css.indexOf("@keyframes " + frames + " {");
            assertThat(at).as(frames).isNotNegative();
            String body = css.substring(at, css.indexOf("\n}", at));
            java.util.regex.Matcher stop = java.util.regex.Pattern.compile("([\\d.]+)%(?:, ([\\d.]+)%)? \\{ opacity: ([\\d.]+); \\}")
                    .matcher(body);
            List<double[]> stops = new java.util.ArrayList<>();
            while (stop.find()) {
                double from = Double.parseDouble(stop.group(1));
                double to = stop.group(2) == null ? from : Double.parseDouble(stop.group(2));
                stops.add(new double[] {from, to, Double.parseDouble(stop.group(3))});
            }
            assertThat(stops).as(frames).hasSizeGreaterThanOrEqualTo(3);
            for (int i = 1; i < stops.size(); i++) {
                if (stops.get(i)[2] != stops.get(i - 1)[2]) {
                    assertThat(stops.get(i)[0] - stops.get(i - 1)[1]).as(frames + ": un passaggio, non uno scatto")
                            .isGreaterThanOrEqualTo(20);
                }
            }
        }
    }

    @Test
    @DisplayName("nella creazione guidata: la miniatura nel sommario di ogni carta, e il manubrio nella carta nuova")
    void theCreationCardHasItsPhotos() {
        List<app.myono.dto.ScannedSchedule.ScannedSet> sets = List.of(
                new app.myono.dto.ScannedSchedule.ScannedSet("8", null, (short) 90));
        app.myono.dto.PlanDraftView draft = new app.myono.dto.PlanDraftView("Gambe", "Perche'.", List.of(
                new app.myono.dto.ScannedSchedule.ScannedExercise("Squat con bilanciere", sets, null, SQUAT),
                new app.myono.dto.ScannedSchedule.ScannedExercise("Il mio circuito", sets, null, null)));
        String html = TemplatePages.view("fragments/plan-create :: steps", new java.util.HashMap<>(java.util.Map.of(
                "draft", draft)));

        int stencil = html.indexOf("<template data-plan-create-exercise-template");
        assertThat(stencil).isNotNegative();
        String cards = html.substring(0, stencil);
        String[] summaries = cards.split("<summary class=\"plan-create-exercise-summary has-thumb\">", -1);
        assertThat(summaries).as("due carte, due miniature").hasSize(3);
        assertThat(summaries[1]).contains("data-exercise-thumb data-exercise-thumb-id=\"" + SQUAT + "\"");
        hasTheSquatPhotos(thumb(summaries[1]));
        assertThat(summaries[2]).contains("data-exercise-thumb").doesNotContain("data-exercise-thumb-id");
        hasTheDumbbell(thumb(summaries[2]));

        String template = html.substring(stencil);
        assertThat(template).contains("<summary class=\"plan-create-exercise-summary has-thumb\">")
                .contains("data-exercise-thumb>");
        hasTheDumbbell(thumb(template));

        hasThePhotoSheet(TemplatePages.main("plan/new", new GymPages.Server().newPlan(null)));
    }

    @Test
    @DisplayName("la miniatura di un nome nuovo la rende il server: le immagini, o il manubrio per un id che non c'è o sbagliato")
    void theServerDrawsTheThumbOfANewName() {
        ExercisePhotoController controller = new ExercisePhotoController(CATALOG);

        org.springframework.ui.ExtendedModelMap squat = new org.springframework.ui.ExtendedModelMap();
        assertThat(controller.thumb(SQUAT, null, squat, new org.springframework.mock.web.MockHttpServletResponse())).isEqualTo(ExercisePhotoController.THUMB);
        hasTheSquatPhotos(thumb(TemplatePages.view(ExercisePhotoController.THUMB, new java.util.HashMap<>(squat))));

        // Dal 24/11 ogni esercizio del catalogo ha la sua immagine: il manubrio resta per quello che il catalogo non ha.
        for (String id : java.util.Arrays.asList("", null, "non-esiste", "<b>x</b>")) {
            org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
            controller.thumb(id, null, model, new org.springframework.mock.web.MockHttpServletResponse());
            assertThat(model.get("photo")).as(String.valueOf(id)).isNull();
            hasTheDumbbell(thumb(TemplatePages.view(ExercisePhotoController.THUMB, new java.util.HashMap<>(model))));
        }
    }

    /**
     * 10/12: senza id la miniatura viene dal nome che Java riconosce, e l'intestazione dice alla carta della creazione se
     * chiedere il gruppo muscolare - solo per un nome che il catalogo non riconosce.
     */
    @Test
    @DisplayName("senza id la miniatura viene dal nome riconosciuto, e l'intestazione dice se chiedere il gruppo")
    void aNameWithoutAnIdSaysWhetherItIsHandWritten() {
        ExercisePhotoController controller = new ExercisePhotoController(CATALOG);
        org.springframework.mock.web.MockHttpServletResponse known = new org.springframework.mock.web.MockHttpServletResponse();
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        controller.thumb("", "Leg extension BFR", model, known);
        assertThat(model.get("photo")).as("riconosciuto: la sua immagine").isNotNull();
        assertThat(known.getHeader(ExercisePhotoController.HAND_WRITTEN)).isEqualTo("0");

        org.springframework.mock.web.MockHttpServletResponse unknown = new org.springframework.mock.web.MockHttpServletResponse();
        controller.thumb("", "Il giro della morte", new org.springframework.ui.ExtendedModelMap(), unknown);
        assertThat(unknown.getHeader(ExercisePhotoController.HAND_WRITTEN)).isEqualTo("1");

        org.springframework.mock.web.MockHttpServletResponse empty = new org.springframework.mock.web.MockHttpServletResponse();
        controller.thumb("", "", new org.springframework.ui.ExtendedModelMap(), empty);
        assertThat(empty.getHeader(ExercisePhotoController.HAND_WRITTEN)).as("nessun nome: niente da chiedere").isEqualTo("0");
    }

    /**
     * Dal 24/11 anche i nostri, con l'illustrazione di RepDB («Trova un GitHub per CrossFit con immagini degli esercizi e
     * caricalo sull'app»): due pose come le foto, o una sola, che non si alterna e non promette un arrivo che non c'è.
     */
    @Test
    @DisplayName("un esercizio nostro con l'illustrazione ha la miniatura: due pose come le foto, una posa senza arrivo")
    void anIllustrationHasOnePoseOrTwo() {
        ExercisePhotoController controller = new ExercisePhotoController(CATALOG);
        assertThat(CATALOG.find("own_wall_ball").orElseThrow().onePose()).isTrue();
        assertThat(CATALOG.find("own_thruster").orElseThrow().onePose()).isFalse();
        for (String id : List.of("own_thruster", "own_wall_ball")) {
            org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
            controller.thumb(id, null, model, new org.springframework.mock.web.MockHttpServletResponse());
            String thumb = thumb(TemplatePages.view(ExercisePhotoController.THUMB, new java.util.HashMap<>(model)));
            app.myono.dto.CatalogExercise exercise = CATALOG.find(id).orElseThrow();
            assertThat(thumb).as(id).startsWith("<a class=\"exercise-thumb has-photos\"")
                    .contains("src=\"" + exercise.thumbnail(0) + "\"")
                    .contains("data-photo-start=\"" + exercise.picture(0) + "\"");
            if (exercise.onePose()) {
                assertThat(thumb).as(id).doesNotContain("-1.webp").doesNotContain("data-photo-end");
                assertThat(thumb.split("<img", -1)).as(id + ": un'immagine sola").hasSize(2);
            } else {
                assertThat(thumb).as(id).contains("src=\"" + exercise.thumbnail(1) + "\"")
                        .contains("data-photo-end=\"" + exercise.picture(1) + "\"");
            }
        }
    }

    @Test
    @DisplayName("app.js chiede la miniatura nuova all'indirizzo del controller, quando il nome sceglie o lascia un esercizio")
    void theCreationAsksForTheNewThumb() throws IOException, NoSuchMethodException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        String path = ExercisePhotoController.class.getMethod("thumb", String.class, String.class,
                        org.springframework.ui.Model.class, jakarta.servlet.http.HttpServletResponse.class)
                .getAnnotation(org.springframework.web.bind.annotation.GetMapping.class).value()[0];
        int at = js.indexOf("fetch('" + path + "?id=' + encodeURIComponent(id)");
        assertThat(at).as("la stessa strada sui due lati").isNotNegative();
        String module = js.substring(js.lastIndexOf("(function () {", at), js.indexOf("})();", at));
        assertThat(module).contains("closest('[data-plan-create-exercise-row]')").contains("[data-exercise-thumb]")
                .contains("document.addEventListener('catalog-picked', aggiorna);")
                .contains("document.addEventListener('change', aggiorna);");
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
                .contains("querySelector('img[data-photo-end]')")
                .contains("classList.toggle('is-one-pose', !fine)");
        assertThat(fill).as("in cattura, e prima dell'apri di casa").isLessThan(js.indexOf("closest('[data-sheet-open]')"));
    }
}
