package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'avviso di uno spostamento a mano (M2, 01/11): la frase e una riga per regola, nel calendario e sulla home, dallo stesso
 * frammento; niente quando lo spostamento non rompe niente.
 */
class TheMoveWarningIsSaidTest {

    @Test
    @DisplayName("una riga per regola rotta, sotto «Fatto»; senza regole rotte niente")
    void eachRuleIsALine() throws java.io.IOException {
        Map<String, Object> model = new HashMap<>();
        model.put("moveWarnings", List.of("planned.broken.RACE_DAY", "planned.broken.TIRED_ZONE"));
        assertThat(TemplatePages.view("fragments/move-warnings :: warnings", model))
                .contains("Resta dove l&#39;hai messa").contains("quel giorno c’è una gara segnata")
                .contains("carica una zona che il check-up dice ancora indolenzita");
        assertThat(TemplatePages.view("fragments/move-warnings :: warnings", new HashMap<>())).doesNotContain("alert");
        for (String page : List.of("src/main/resources/templates/training/planned.html",
                "src/main/resources/templates/dashboard/index.html")) {
            assertThat(java.nio.file.Files.readString(java.nio.file.Path.of(page))).as(page)
                    .contains("fragments/move-warnings :: warnings");
        }
    }
}
