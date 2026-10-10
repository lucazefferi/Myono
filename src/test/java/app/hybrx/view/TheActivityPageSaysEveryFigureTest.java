package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ActivityDetail;

/**
 * Luca, 10/10, con la corsa letta da cinque screen di Garmin accanto alla sua pagina: <i>«non ha caricato tutti i dati
 * che gli ho dato»</i>. La frequenza massima e le calorie erano salvate, e la pagina non le diceva per nessun
 * allenamento; la potenza non arrivava nemmeno.
 */
class TheActivityPageSaysEveryFigureTest {

    /** La corsa del 6/10: 4,01 km in 22:45, battito 149 e 166, 315 kcal, 348 e 536 W, dislivello 16 m. */
    private static ActivityDetail theRun(String source, boolean measured) {
        return new ActivityDetail(UUID.randomUUID(), Instant.parse("2026-10-06T16:41:00Z"), "RUNNING", "Corsa", 1365,
                4010.0, 340.0, 149, 348, 536, 82, List.of(), source, null, 1365, false, null, 166, 315, measured, 16.0);
    }

    private static String figures(ActivityDetail activity) {
        String page = ActivityPages.render(new ActivityPages.Server().open(activity, Map.of()));
        return TemplatePages.element(page, "<div class=\"metric-grid\"");
    }

    @Test
    @DisplayName("la massima, le calorie, il dislivello e la potenza, accanto alla media")
    void everyFigureIsSaid() {
        assertThat(figures(theRun("PHOTO", true)))
                .contains("FC media").contains("149 bpm")
                .contains("FC max").contains("166 bpm")
                .contains(">Calorie<").contains("315 kcal")
                .contains("Dislivello").contains("16 m")
                .contains("Potenza media").contains("348 W").contains("536 W");
    }

    @Test
    @DisplayName("le calorie di uno scritto a mano sono la nostra stima, e lo dicono")
    void anEstimateSaysSo() {
        assertThat(figures(theRun("MANUAL", false))).contains("Calorie (stima)");
    }
}
