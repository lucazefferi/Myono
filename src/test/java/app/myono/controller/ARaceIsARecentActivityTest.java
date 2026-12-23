package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.FinishedRace;
import app.myono.dto.LastSessionCard;
import app.myono.dto.ResultView;
import app.myono.dto.TrainingDay;
import app.myono.dto.WorkoutRating;
import app.myono.model.EventKind;
import app.myono.model.SportType;

/**
 * Una gara finita è una riga delle attività recenti della home.
 *
 * <p>Chiesto il 04/10: <i>«le gare completate devono apparire in allenamenti (rinominare in attività
 * recenti)»</i>. La riga è quella di un allenamento - la sagoma, il nome, l'ora e il tipo - e sotto le
 * caselle del risultato; tutta la riga porta al foglio del risultato, e non ha comandi in coda: una X
 * qui cancellerebbe dalla home una data segnata.
 */
class ARaceIsARecentActivityTest {

    private static final LocalDate SUNDAY = LocalDate.of(2026, 9, 27);

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static AthleteEventView half(EventKind kind, LocalTime startsAt) {
        return new AthleteEventView(UUID.randomUUID(), SUNDAY, kind, "Mezza di Verona", null, SportType.RUNNING,
                -1, startsAt, (short) 120, null, false);
    }

    private static FinishedRace withResult(AthleteEventView event) {
        return new FinishedRace(event, new ResultView("1:42:07", new BigDecimal("21.1"), (short) 168, null, null), 4, null);
    }

    private static LastSessionCard run(String start) {
        return new LastSessionCard(new ActivitySummary(UUID.randomUUID(), Instant.parse(start),
                SportType.RUNNING.id(), null, 1739, 6010.0, 289.3, 158, 171, 62.0, 89, 400, 540,
                "FIT_UPLOAD", null, null, null, null), 4, WorkoutRating.none(), null);
    }

    /** The race block alone: from its opening tag to the next block or the end of the card. */
    private static String raceBlock(String card) {
        int start = card.indexOf("last-session-race");
        assertThat(start).as("la gara ha il suo blocco").isPositive();
        int next = card.indexOf("class=\"last-session-block", start + 1);
        return card.substring(start, next < 0 ? card.length() : next);
    }

    private static String text(String html) {
        return html.replaceAll("(?s)<[^>]+>", " ").replace("&#39;", "'").replaceAll("\\s+", " ").strip();
    }

    @Test
    @DisplayName("la gara con il suo risultato: il nome, l'ora e il tipo, le caselle, e la riga porta al risultato")
    void aRaceWithItsResult() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        AthleteEventView event = half(EventKind.RACE, LocalTime.of(9, 30));

        String card = TheGymCardAlwaysHasFourTilesTest.renderCard(
                List.of(new TrainingDay(SUNDAY, List.of(), List.of(withResult(event)))));
        String race = raceBlock(card);

        assertThat(race).contains("href=\"/programma?risultato=" + event.id() + "#gare\"");
        assertThat(text(race))
                .contains("Mezza di Verona dom 27 set · 09:30 Gara")
                .contains("Distanza 21,1 km")
                .contains("Tempo 1:42:07")
                .contains("Passo medio 4:50/km")
                .contains("Zona FC Zona 4 · 168 bpm");
        assertThat(race).as("nessun comando in coda: né condividi, né grafici, né la X")
                .doesNotContain("session-share").doesNotContain("last-session-charts")
                .doesNotContain("session-delete");
    }

    /** Senza risultato, una casella dice che manca: la riga ha la stessa forma, e porta al foglio. */
    @Test
    @DisplayName("la gara senza risultato ha una casella che dice che manca")
    void aRaceWithoutAResult() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        AthleteEventView event = half(EventKind.TEST, null);

        String card = TheGymCardAlwaysHasFourTilesTest.renderCard(
                List.of(new TrainingDay(SUNDAY, List.of(), List.of(new FinishedRace(event, null, null, null)))));

        assertThat(text(raceBlock(card)))
                .as("senza ora il giorno e poi il tipo, senza il punto davanti")
                .contains("Mezza di Verona dom 27 set Test")
                .contains("Com'è andata? Da scrivere");
    }

    /**
     * Il giorno della gara e della corsa: la gara prima, poi la corsa, anche in un giorno che non è l'ultimo; dal 16/12 sono due
     * righe dell'elenco (fino ad allora carte piccole del giorno prima): la gara con la data corta e il suo tipo.
     */
    @Test
    @DisplayName("la gara viene prima della corsa del suo giorno, anche in un giorno che non è l'ultimo")
    void theRaceComesFirstAndTheFoldCountsIt() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        AthleteEventView event = half(EventKind.RACE, LocalTime.of(9, 30));

        String card = TheGymCardAlwaysHasFourTilesTest.renderCard(List.of(
                new TrainingDay(SUNDAY.plusDays(2), List.of(run("2026-09-29T16:00:00Z")), List.of()),
                new TrainingDay(SUNDAY, List.of(run("2026-09-27T07:31:00Z")), List.of(withResult(event)))));

        int second = card.indexOf("class=\"recent-row\"", card.indexOf("class=\"recent-row\"") + 1);
        String before = card.substring(second);
        String first = before.substring(before.indexOf("class=\"last-session-mini\""));
        first = first.substring(0, first.indexOf("</summary>"));
        assertThat(text(first)).as("la gara prima della corsa dello stesso giorno")
                .as("il tempo scritto al posto dell'ora: a destra c'è l'anteprima, come nelle altre righe (22/12)")
                .contains("Mezza di Verona 27 set · 1:42:07 Gara");
        assertThat(before.indexOf("Mezza di Verona")).isLessThan(before.indexOf("href=\"/activities/"));
    }

    /** Luca, 22/12: «Attività recenti deve sempre mostrare battito o silouette», e una gara non aveva né l'una né l'altra. */
    @Test
    @DisplayName("la riga chiusa di una gara ha la sagoma della sua disciplina, o quella della sua corsa")
    void theClosedRowOfARaceHasAPreview() {
        app.myono.dto.MuscleMap grey = new app.myono.dto.MuscleMap(false, 0, List.of());
        FinishedRace alone = new FinishedRace(half(EventKind.RACE, null), null, null, null, grey);
        FinishedRace withItsRun = new FinishedRace(half(EventKind.RACE, null), null, null,
                run("2026-09-27T07:31:00Z").withSport(grey));

        for (FinishedRace race : List.of(alone, withItsRun)) {
            String card = TheGymCardAlwaysHasFourTilesTest.renderCard(
                    List.of(new TrainingDay(SUNDAY, List.of(), List.of(race))));
            String row = card.substring(card.indexOf("class=\"last-session-mini\""));
            assertThat(row.substring(0, row.indexOf("</summary>"))).contains("last-session-mini-preview is-muscles");
        }
    }

    /**
     * La gara e la sua corsa sono una riga (04/10: «bisogna che siano collegate»): condividi e grafici della
     * corsa, la riga piccola dice da dove vengono le cifre, e le caselle che l'atleta non ha scritto le
     * riempie l'orologio. La X no: la riga è una data segnata.
     */
    @Test
    @DisplayName("la gara con la sua corsa: una riga, condividi e grafici della corsa, le cifre dell'orologio")
    void aRaceWithItsRun() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        AthleteEventView event = half(EventKind.RACE, LocalTime.of(9, 30));
        LastSessionCard watch = run("2026-09-27T07:31:00Z");

        String race = raceBlock(TheGymCardAlwaysHasFourTilesTest.renderCard(List.of(
                new TrainingDay(SUNDAY, List.of(), List.of(new FinishedRace(event, null, 4, watch))))));

        assertThat(race)
                .contains("hx-get=\"/story/" + watch.activity().id() + "\"")
                .contains("href=\"/activities/" + watch.activity().id() + "\"")
                .contains("href=\"/programma?risultato=" + event.id() + "#gare\"")
                .doesNotContain("session-delete");
        assertThat(text(race))
                .contains("Mezza di Verona dom 27 set · 09:30 Gara File .FIT")
                .contains("Distanza 6,0 km")
                .contains("Tempo 28:59")
                .contains("Passo medio 4:49/km")
                .contains("Zona FC Zona 4 · 158 bpm")
                .doesNotContain("Da scrivere");
    }
}
