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

    @Test
    @DisplayName("la dinamica di corsa: oscillazione in centimetri, rapporto verticale, tempo di contatto (14/10)")
    void theRunningFormIsSaid() {
        ActivityDetail run = theRun("FIT_UPLOAD", true);
        ActivityPages.Server server = new ActivityPages.Server();
        org.mockito.Mockito.when(server.queries.runningForm(run.id(), ActivityPages.ATHLETE)).thenReturn(
                new app.hybrx.dto.RunningForm(new java.math.BigDecimal("84.0"), new java.math.BigDecimal("7.8"), 245));

        String page = ActivityPages.render(server.open(run, Map.of()));

        assertThat(TemplatePages.element(page, "<div class=\"metric-grid\""))
                .contains("Oscillazione verticale").contains("8,4 cm")
                .contains("Rapporto verticale").contains("7,8 %")
                .contains("Tempo di contatto").contains("245 ms");
        assertThat(figures(run)).as("senza, nessuna casella vuota").doesNotContain("Oscillazione verticale");
    }

    @Test
    @DisplayName("i grafici ricostruiti da uno screenshot lo dicono, quelli di un orologio no")
    void chartsFromAPhotoSaySo() {
        ActivityDetail run = theRun("PHOTO", true);
        ActivityPages.Server server = new ActivityPages.Server();
        org.mockito.Mockito.when(server.telemetry.isEstimate(run.id(), ActivityPages.ATHLETE)).thenReturn(true);
        assertThat(ActivityPages.render(server.open(run, Map.of(), true, new app.hybrx.dto.ActivityLaps(List.of()))))
                .contains("Ricostruiti dagli screenshot").contains("id=\"chart-ground-contact\"");

        ActivityPages.Server watch = new ActivityPages.Server();
        assertThat(ActivityPages.render(watch.open(run, Map.of(), true, new app.hybrx.dto.ActivityLaps(List.of()))))
                .doesNotContain("Ricostruiti dagli screenshot");
    }
}
