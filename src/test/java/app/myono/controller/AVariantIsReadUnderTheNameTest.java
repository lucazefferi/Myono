package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlanExerciseView;
import app.myono.dto.TrainingPlanView;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.view.GymPages;
import app.myono.view.TemplatePages;

/**
 * <b>The variant is read under the name, where the exercise is</b> (24/12). Beside the name on one line - «Panca piana con
 * bilanciere · braccio singolo» - the dots of the row cut it off in the recap of a workout («Panca piana con bilan…»), and
 * the page of the saved schedule did not say it at all, though the next «Esegui» starts from it. Now it is a line of its
 * own, cut by its own dots, in both.
 */
class AVariantIsReadUnderTheNameTest {

    private static String sheet() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private static String recapRow(String page, String exercise) {
        for (String row : page.split("class=\"session-recap-row")) {
            if (row.contains("<span class=\"session-recap-label\">" + exercise + "</span>")) {
                return row;
            }
        }
        throw new AssertionError("no row of the recap for " + exercise);
    }

    @Test
    @DisplayName("nel riepilogo della seduta la variante sta sotto il nome, su una riga con i suoi puntini")
    void theRecapSaysItUnderTheName() throws IOException {
        WorkoutExerciseLogView bench = TrackerPages.inVariante(TrackerPages.esercizio("Panca piana con bilanciere",
                List.of(TrackerPages.serie("8", "40", true))), "braccio singolo");
        WorkoutExerciseLogView lat = TrackerPages.esercizio("Lat machine", List.of(TrackerPages.serie("8", "40", true)));
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Parte alta", Instant.parse("2026-12-22T17:00:00Z"),
                Instant.parse("2026-12-22T18:00:00Z"), null, null, List.of(bench, lat), null);

        String page = new TrackerPages().with(workout).open(workout.id()).page();

        assertThat(recapRow(page, "Panca piana con bilanciere")).as("the name alone, and the variant on its line")
                .contains("<small class=\"session-recap-variant\">variante braccio singolo</small>")
                .doesNotContain("Panca piana con bilanciere · braccio singolo");
        assertThat(recapRow(page, "Lat machine")).as("no variant, no line").doesNotContain("session-recap-variant");
        assertThat(sheet()).as("each line is cut by its own dots: a long name never hides the variant")
                .contains(".session-recap-name > * { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }")
                .doesNotContain(".session-recap-name { min-width: 0; overflow: hidden;");
    }

    @Test
    @DisplayName("nella scheda salvata la riga dice la variante che la scheda ricorda, e la nasconde se il nome diventa un altro")
    void theScheduleSaysItOnItsRow() throws IOException {
        PlanExerciseView bench = new PlanExerciseView(UUID.randomUUID(), "Panca piana con bilanciere", null,
                List.of(GymPages.serie(1, "8", "60.00", 90)), null, null, true, null, "braccio singolo");
        TrainingPlanView plan = GymPages.scheda("Parte alta", bench, GymPages.esercizio("Lat machine", 3));

        String form = TemplatePages.element(GymPages.planPage(new GymPages.Server().reading(plan)), "id=\"palestra\"")
                .replaceAll("\\s+", " ");

        String line = "<small class=\"plan-create-exercise-summary-variant\" data-plan-create-summary-variant"
                + " data-variant-of=\"Panca piana con bilanciere\">variante braccio singolo</small>";
        assertThat(form).as("under the name of its row").contains(line);
        assertThat(form.split("data-plan-create-summary-variant", -1).length - 1).as("only the row that has one").isEqualTo(1);
        assertThat(form.indexOf(line)).as("the first row, not the second").isLessThan(form.indexOf("Lat machine"));

        assertThat(Files.readString(Path.of("src/main/resources/static/js/app.js")))
                .as("another exercise on the row: saving drops the variant, and the row stops saying it at once")
                .contains("variant.hidden = typed.toLowerCase() !== (variant.getAttribute('data-variant-of') || '').trim().toLowerCase();");
        String sheet = sheet();
        String narrow = ":is([data-plan-create-block-list], [data-plan-create-exercise-list]).is-glance > details:not([open]) ";
        assertThat(sheet).as("closed and narrow, the variant takes a line of its own under the name and the sets")
                .contains(narrow + ".plan-create-exercise-summary-variant { order: 1; flex: 0 0 100%; }");
        assertThat(sheet.indexOf(narrow + ".plan-create-exercise-summary-copy { flex-wrap: wrap; row-gap: 4px; }"))
                .as("after the rule that lays the row out, or its gap would win")
                .isGreaterThan(sheet.indexOf(narrow + ".plan-create-exercise-summary-copy {\n  display: flex;"));
    }
}
