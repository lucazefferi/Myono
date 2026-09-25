package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.LastSessionCard;
import app.hybrx.dto.WorkoutRating;
import app.hybrx.model.SportType;

/**
 * La carta dell'ultima sessione dice, in una parola, dove sono i dettagli dell'allenamento.
 *
 * <p>Chiesto il 25/09 da Luca, con la carta di una corsa sul telefono e una riga tracciata accanto
 * alla data: <i>«l'attività si apre cliccando il nome ma non è intuitivo, aggiungi una scritta
 * piccola in colore accento "vedi dettagli attività" che rimanda ai dettagli dell'attività e al
 * form dove poter modificare il tempo effettivo»</i>. Il nome portava già al dettaglio, ma un titolo
 * non si legge come una porta.
 *
 * <p>Reso e non letto: la domanda è se sulla carta vera, accanto alla data, c'è la scritta e porta
 * alla stessa pagina del nome.
 */
class TheWorkoutSaysWhereItsDetailsAreTest {

    @Test
    @DisplayName("accanto alla data c'e' «Vedi dettagli attività», che porta al dettaglio")
    void theDateRowNamesTheWayIn() {
        UUID id = UUID.randomUUID();
        String html = TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(run(id), 4, WorkoutRating.none(), null));

        // Fra la riga della data e le caselle dei numeri: e' li' che l'ha segnata, accanto alla data.
        int riga = html.indexOf("last-session-when");
        int caselle = html.indexOf("<ul class=\"metric-grid\"", riga);
        assertThat(riga).as("la riga della data").isPositive();
        assertThat(html.substring(riga, caselle))
                .as("la scritta sta nella riga della data, e porta dove porta il nome")
                .contains("11:35")
                .containsPattern("<a class=\"last-session-open\"\\s+href=\"/activities/" + id + "\">"
                        + "\\s*Vedi dettagli attività\\s*</a>");
    }

    private static ActivitySummary run(UUID id) {
        return new ActivitySummary(id, Instant.parse("2026-09-25T09:35:00Z"),
                SportType.RUNNING.id(), null, 1739, 6010.0, 289.3, 158, 171, 62.0, 89, 400, 540,
                "STRAVA", null, null);
    }
}
