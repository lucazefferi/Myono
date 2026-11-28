package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivityDetail;
import app.myono.dto.WorkoutSessionView;
import app.myono.view.ActivityPages;
import app.myono.view.TemplatePages;

/**
 * «Carica foto o file .FIT» anche nella pagina dell'allenamento (24/10, Luca, alla domanda se volerlo anche li': <i>«Anche
 * nella pagina dell'allenamento»</i>). Lo stesso comando e lo stesso foglio della home, sulla riga di {@code activities}:
 * quella della pagina per un allenamento importato, quella che la seduta ha scritto a «Termina» per la palestra fatta
 * qui. Il .FIT porta con se' da dove parte ({@code from}), e la X del foglio torna alla pagina.
 */
class TheWorkoutPageUploadsItsDataTest {

    @Test
    @DisplayName("la pagina di un'attivita': il comando, e il suo foglio che parte da li' e ci torna")
    void theActivityPageHasIt() {
        ActivityDetail run = ActivityPages.corsa();
        UUID id = run.id();
        String page = ActivityPages.render(new ActivityPages.Server().open(run, Map.of()));

        assertThat(TemplatePages.element(page, "class=\"manual-entry manual-entry-open workout-load\""))
                .contains("href=\"/activities/" + id + "?dati=" + id + "#carica-" + id + "\"")
                .contains("data-sheet-open=\"carica-" + id + "\"").contains("Carica screen o file .FIT del tuo allenamento");
        String sheet = TemplatePages.element(page, "id=\"carica-" + id + "\"");
        assertThat(sheet).contains("action=\"/import/onto/" + id + "\"")
                .contains("name=\"from\" value=\"attivita\"")
                .contains("href=\"/activities/" + id + "\"")
                .as("chiuso, se il server non l'ha scelto").doesNotContain(" open=\"open\"");
        assertThat(page.indexOf("class=\"manual-entry manual-entry-open workout-load\"")).as("sopra a «Elimina attivita'», in fondo")
                .isLessThan(page.indexOf("class=\"activity-delete\""));
    }

    @Test
    @DisplayName("la pagina di una seduta finita: il comando sulla riga che ha scritto; una seduta in corso non ce l'ha")
    void theSessionPageHasIt() {
        TrackerPages pages = new TrackerPages();
        WorkoutSessionView done = TrackerPages.finita();
        UUID activity = UUID.randomUUID();
        pages.with(done);
        when(pages.activities.activityOfSession(TrackerPages.ATHLETE, done.id())).thenReturn(Optional.of(activity));

        String page = main(pages.open(done.id()));
        assertThat(TemplatePages.element(page, "class=\"manual-entry manual-entry-open workout-load\""))
                .contains("href=\"/sessions/" + done.id() + "?dati=" + activity + "#carica-" + activity + "\"");
        assertThat(TemplatePages.element(page, "id=\"carica-" + activity + "\""))
                .contains("name=\"from\" value=\"seduta\"").contains("href=\"/sessions/" + done.id() + "\"");

        TrackerPages open = new TrackerPages();
        WorkoutSessionView running = TrackerPages.inCorso();
        open.with(running);
        assertThat(main(open.open(running.id()))).doesNotContain("workout-load");
        verify(open.activities, never()).activityOfSession(any(), any());
    }

    /** Il <main> della pagina della seduta, con il modello che il controller ha scritto. */
    private static String main(TrackerPages.Answer answer) {
        Map<String, Object> model = new java.util.HashMap<>(answer.model());
        model.put("when", new AthleteTimeFormat(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.main("session/index", model);
    }
}
