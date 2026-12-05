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
 * più?»</i>. I grafici li disegna {@code /activities/{id}}, e la seduta ora ci porta quando le serie ci sono.
 */
class TheSessionPageLeadsToItsChartsTest {

    @Test
    @DisplayName("una seduta finita con le serie sulla sua riga porta ai grafici; senza serie la carta non c'è")
    void theSeriesAreReachable() {
        TrackerPages pages = new TrackerPages();
        WorkoutSessionView done = TrackerPages.finita();
        UUID activity = UUID.randomUUID();
        pages.with(done);
        when(pages.activities.activityOfSession(TrackerPages.ATHLETE, done.id())).thenReturn(Optional.of(activity));
        when(pages.telemetry.hasDetailedData(activity, TrackerPages.ATHLETE)).thenReturn(true);

        String page = main(pages.open(done.id()));
        assertThat(TemplatePages.element(page, "class=\"card session-charts\""))
                .contains("href=\"/activities/" + activity + "#charts\"").contains("Vedi i grafici");

        TrackerPages without = new TrackerPages();
        without.with(done);
        when(without.activities.activityOfSession(TrackerPages.ATHLETE, done.id())).thenReturn(Optional.of(activity));
        assertThat(main(without.open(done.id()))).doesNotContain("session-charts");
    }

    /** Il <main> della pagina della seduta, con il modello che il controller ha scritto. */
    private static String main(TrackerPages.Answer answer) {
        Map<String, Object> model = new HashMap<>(answer.model());
        model.put("when", new AthleteTimeFormat(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.main("session/index", model);
    }
}
