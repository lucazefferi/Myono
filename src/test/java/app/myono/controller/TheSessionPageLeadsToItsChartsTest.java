package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutSessionView;
import app.myono.view.TemplatePages;

/**
 * I grafici di una seduta finita (05/12). Davide aveva caricato gli screen della corsa registrata dal vivo e unita a Salute:
 * il coach li ha letti, il server ne ha scritto le serie sulla riga di activities della seduta (nel registro «Charts of a
 * photo on activity …: WRITTEN (222 readings)»), e la pagina che la home e lo storico aprono - {@code /sessions/{id}} -
 * non portava ai grafici: <i>«Prima lo faceva bene [...] Caricava i dati, creava i grafici e tutto. Perché non lo fa
 * più?»</i>. Dal 05/12 la seduta li disegna lei, già aperti, con il frammento della pagina dell'allenamento.
 */
class TheSessionPageLeadsToItsChartsTest {

    @Test
    @DisplayName("una seduta finita con le serie sulla sua riga ha i grafici già aperti; senza serie non ci sono")
    void theSeriesAreReachable() {
        TrackerPages pages = new TrackerPages();
        WorkoutSessionView done = TrackerPages.finita();
        UUID activity = UUID.randomUUID();
        pages.with(done);
        when(pages.activities.activityOfSession(TrackerPages.ATHLETE, done.id())).thenReturn(Optional.of(activity));
        when(pages.telemetry.hasDetailedData(activity, TrackerPages.ATHLETE)).thenReturn(true);
        app.myono.dto.ActivityDetail detail = org.mockito.Mockito.mock(app.myono.dto.ActivityDetail.class);
        when(detail.id()).thenReturn(activity);
        when(detail.cadenceUnitKey()).thenReturn("cadence.unit.spm");
        when(detail.detailKeptUntil()).thenReturn(java.time.Instant.parse("2027-06-05T00:00:00Z"));
        when(pages.activityQueries.detail(activity, TrackerPages.ATHLETE)).thenReturn(detail);

        String page = main(pages.open(done.id()));
        // Già aperti, nella pagina (Luca, 05/12: «i grafici devono essere già tutti aperti»): le tele, non un collegamento.
        assertThat(TemplatePages.element(page, "id=\"charts\""))
                .contains("data-activity-id=\"" + activity + "\"").contains("id=\"chart-hr\"")
                .doesNotContain("Vedi i grafici");

        TrackerPages without = new TrackerPages();
        without.with(done);
        when(without.activities.activityOfSession(TrackerPages.ATHLETE, done.id())).thenReturn(Optional.of(activity));
        assertThat(main(without.open(done.id()))).doesNotContain("id=\"charts\"");
    }

    /** Il <main> della pagina della seduta, con il modello che il controller ha scritto. */
    private static String main(TrackerPages.Answer answer) {
        Map<String, Object> model = new HashMap<>(answer.model());
        model.put("when", new AthleteTimeFormat(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.main("session/index", model);
    }
}
