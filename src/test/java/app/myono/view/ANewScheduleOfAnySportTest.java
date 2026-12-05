package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.controller.TrainingPlanController;
import app.myono.model.SportType;

/**
 * «Crea nuova scheda» (03/12, Luca: «voglio un comando "crea nuova scheda" che permette di creare nuove schede di qualsiasi
 * disciplina»): la voce del menu sotto «Le tue schede», e la pagina con una riga per ogni sport delle schede, verso la sua
 * creazione.
 */
class ANewScheduleOfAnySportTest {

    @Test
    @DisplayName("una tessera con la foto per ogni sport delle schede, verso la sua creazione, e la voce nel menu")
    void everySportHasItsRow() throws java.io.IOException {
        Map<String, Object> model = new HashMap<>();
        model.put("createChoices", SportType.forSchedules().stream()
                .map(sport -> new TrainingPlanController.CreateChoice(sport, SportType.iconFor(sport.id()),
                        sport.name().toLowerCase(java.util.Locale.ROOT)))
                .toList());
        String page = TemplatePages.main("training/plan-create", model);
        for (SportType sport : SportType.forSchedules()) {
            assertThat(page).contains("href=\"/plans/new?sport=" + sport.id() + "\"");
        }
        // Dal 04/12 tessere con la foto, solo il nome (Luca: «uguali ovunque, solo con nome disciplina»); la frase intera resta
        // a chi legge lo schermo.
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        for (SportType sport : SportType.forSchedules()) {
            String key = sport.name().toLowerCase(java.util.Locale.ROOT);
            assertThat(page).contains("data-sport=\"" + key + "\"");
            assertThat(css).as("la foto di " + key).contains(".plan-tile[data-sport=\"" + key + "\"] { background-image:");
        }
        assertThat(page).contains("class=\"plan-tile\"").contains(">Hyrox<").contains(">Palestra<")
                .contains("aria-label=\"Nuova scheda di Hyrox\"").doesNotContain("record-tile")
                .doesNotContain("live.choice.new.");
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/layout.html")))
                .contains("th:href=\"@{/plans/crea}\"")
                .contains("#{menu.plan.create}");
    }
}
