package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.MuscleMap;

/**
 * Luca, 21/12, on the opened gym card: <i>«Ogni scheda memorizzata deve mostrare silouette dei muscoli allenati facendola
 * tutta, idem aprendola»</i>. The map sits under the exercises, says what the card trains, and has no tonnage.
 */
class ASavedCardShowsItsMusclesTest {

    @Test
    @DisplayName("la scheda aperta ha le sagome sotto gli esercizi, con le quote e senza i chili")
    void theOpenedCardHasItsMusclesUnderTheExercises() {
        Map<String, Object> model = new HashMap<>(new GymPages.Server().open(GymPages.forzaA(), null));
        model.put("planMuscles", new MuscleMap(false, 3200, List.of(new MuscleMap.Group(Muscle.CHEST, 2000, 62, "#e81c24"),
                new MuscleMap.Group(Muscle.TRICEPS, 1200, 38, "#f8b238"))));
        String page = GymPages.planPage(model);

        String map = TemplatePages.element(page, "class=\"card muscle-map is-plan\"");
        assertThat(map).contains("Cosa alleni con questa scheda").contains("Pettorali").contains("62%")
                .doesNotContain("Tonnellaggio").doesNotContain("data-sheet-open");
        assertThat(map.split("<svg role=\"img\"", -1)).as("fronte e retro").hasSize(3);
        assertThat(page.indexOf("class=\"card muscle-map is-plan\"")).as("sotto gli esercizi")
                .isGreaterThan(page.indexOf("id=\"plan-read\""));

        assertThat(GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null)))
                .as("senza muscoli niente mappa").doesNotContain("muscle-map");
    }
}
