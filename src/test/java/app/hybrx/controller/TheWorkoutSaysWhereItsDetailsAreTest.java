package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * <p>Reso e non letto: la domanda è se sulla carta vera c'è il bottone, dove l'ha messo, e porta
 * alla stessa pagina del nome.
 */
class TheWorkoutSaysWhereItsDetailsAreTest {

    @Test
    @DisplayName("sotto al nome, sulla riga di «Elimina», c'e' il bottone «Vedi dettagli attività»")
    void theWayInSitsUnderTheName() {
        UUID id = UUID.randomUUID();
        String html = TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(run(id), 4, WorkoutRating.none(), null));

        // Prima accanto alla data; poi, sul telefono, una freccia l'ha portato sotto al nome, nello
        // spazio vuoto a sinistra di «Elimina»: «spostalo qua sotto». Una riga sola per i due
        // comandi, fra il titolo e la data.
        int titolo = html.indexOf("</h3>");
        int riga = html.indexOf("class=\"last-session-actions\"");
        int data = html.indexOf("last-session-when");
        assertThat(riga).as("la riga dei comandi viene dopo il titolo e prima della data")
                .isGreaterThan(titolo).isLessThan(data);
        String comandi = html.substring(riga, data);
        assertThat(comandi)
                .as("il bottone porta dove porta il nome, e sta prima di «Elimina»")
                .containsPattern("<a class=\"last-session-open\"\\s+href=\"/activities/" + id + "\">")
                .contains("class=\"session-delete\"");
        assertThat(comandi.indexOf("last-session-open"))
                .isLessThan(comandi.indexOf("session-delete"));
        int porta = comandi.indexOf("class=\"last-session-open\"");
        assertThat(comandi.substring(porta, comandi.indexOf("</a>", porta)))
                .contains("Vedi dettagli attività");
        assertThat(html.substring(data, html.indexOf("<ul class=\"metric-grid\"", data)))
                .as("la riga della data torna a dire solo quando")
                .doesNotContain("last-session-open");
    }

    /**
     * Una seduta di palestra fatta qui porta alla pagina della seduta, quella dello storico.
     *
     * <p>Luca, 25/09, con le due schermate accanto: <i>«Palestra no, se clicco "vedi dettagli
     * attività" mi fa vedere solo un badge "palestra" e modificare la durata, mentre da storico mi fa
     * correttamente vedere tutti gli esercizi fatti»</i>. La carta portava alla riga compagna in
     * {@code activities}, che per una seduta di palestra ha la durata e nient'altro; lo storico porta
     * a {@code /sessions/{id}}, con le serie. Stessa porta per il nome e per il bottone.
     */
    @Test
    @DisplayName("una seduta di palestra fatta qui apre la pagina della seduta, come dallo storico")
    void aGymSessionOpensItsSessionPage() {
        UUID session = UUID.randomUUID();
        ActivitySummary gym = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-09-25T16:55:00Z"),
                SportType.STRENGTH.id(), "Metabolico", 99, null, null, null, null, null, null, null, 40,
                "IN_APP", session, null);

        String html = TheGymCardAlwaysHasFourTilesTest.render(new LastSessionCard(gym, null, WorkoutRating.none(), 2970));

        assertThat(html).containsPattern("<a class=\"last-session-open\"\\s+href=\"/sessions/" + session + "\">")
                .containsPattern("<a class=\"session-title-link\"\\s+href=\"/sessions/" + session + "\">")
                .doesNotContain("href=\"/activities/" + gym.id() + "\"");
    }

    /**
     * E la porta è un bottone, fatto come le tessere della carta: <i>«rendilo in bottone, tessera
     * mosaico effetto metallico, 4px di spessore luci e ombre realistiche»</i>, con <i>«un piccolo
     * triangolino con vertice verso destra nella parte destra del bottone, dopo il testo»</i>
     * (25/09).
     *
     * <p>Era nata come eccezione alla regola dei bottoni piatti, e lo stesso giorno è diventata la
     * regola di tutti. Dal 27/09 i bottoni sono metallo bombato con il bordo tagliato e sei pixel di
     * fianco (<i>«tutti i bottoni cliccabili»</i>, Luca), e la porta è uno di loro: la sua materia la
     * disegna la regola di casa, che la nomina ({@code ButtonDominoStyleTest} la chiede alla cascata,
     * nei due temi). Qui si tiene la sua forma; se è quella giusta lo dice il rendering.
     */
    @Test
    @DisplayName("e la porta e' un bottone della casa, alto 44, con il triangolino a destra")
    void theWayInIsATile() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"),
                StandardCharsets.UTF_8);
        String house = css.substring(0, css.indexOf("background: var(--button-face)"));
        assertThat(house.substring(house.lastIndexOf('}') + 1))
                .as("la regola di tutti i bottoni nomina la porta")
                .containsPattern("(?m)^a\\.last-session-open,?$");
        assertThat(rule(css, ".last-session-open {"))
                .as("e la regola sua non ridisegna la materia: una seconda copia resterebbe indietro")
                .doesNotContain("background:")
                .doesNotContain("box-shadow:")
                .contains("min-height: 44px");
        assertThat(rule(css, ".last-session-open::after {"))
                .as("un triangolo pieno, dopo il testo, col vertice a destra: il lato sinistro pieno"
                        + " e i due verticali trasparenti")
                .containsPattern("border-left:\\s*\\d+px solid currentColor")
                .contains("border-top-color: transparent")
                .contains("border-bottom-color: transparent");
    }

    private static String rule(String css, String selector) {
        int inizio = css.indexOf(selector);
        assertThat(inizio).as("la regola %s", selector).isPositive();
        return css.substring(inizio, css.indexOf('}', inizio));
    }

    private static ActivitySummary run(UUID id) {
        return new ActivitySummary(id, Instant.parse("2026-09-25T09:35:00Z"),
                SportType.RUNNING.id(), null, 1739, 6010.0, 289.3, 158, 171, 62.0, 89, 400, 540,
                "STRAVA", null, null);
    }
}
