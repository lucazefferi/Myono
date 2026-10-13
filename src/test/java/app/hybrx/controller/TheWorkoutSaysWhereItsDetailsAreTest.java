package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.LastSessionCard;
import app.hybrx.dto.TrainingDay;
import app.hybrx.dto.WorkoutRating;
import app.hybrx.model.SportType;

/**
 * <b>La riga in cima a ogni allenamento della carta «Ultima sessione»</b> (27/09), e la porta ai suoi
 * grafici e dettagli.
 *
 * <p>La scelta, parola per parola (Luca, 27/09): <i>«A con aggiunta dell'icona in foto come collegamento
 * ai grafici e dettagli. Ordine: condividi, grafici, x»</i>. Prima aveva detto cosa non gli piaceva:
 * <i>«non mi piace il bottone vedi attività, non mi piace "altri" perché di fianco c'è la data con un
 * altro simbolo espandi, non mi piace il bottone elimina»</i>.
 *
 * <p>Quindi al posto di titolo, badge, «Vedi dettagli attività», «Elimina» e la riga della data, una
 * riga come quelle dello storico: la sagoma, il nome che porta al dettaglio (25/09: <i>«il nome deve
 * essere un link che porta al dettaglio allenamento»</i>), sotto l'ora e l'origine, e in coda i tre
 * comandi. La porta ai dettagli resta evidente - era la ragione del bottone del 25/09, <i>«l'attività si
 * apre cliccando il nome ma non è intuitivo»</i> - ed è l'icona dei grafici.
 *
 * <p>Reso e non letto: la domanda è in che ordine stanno i comandi sulla riga vera, e dove portano.
 */
class TheWorkoutSaysWhereItsDetailsAreTest {

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("in coda alla riga i grafici, condividi, i grafici con il «+»; la X dopo la riga, sopra all'ultimo (13/10)")
    void shareThenChartsThenX() {
        UUID id = UUID.randomUUID();
        String row = row(TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(run(id), 4, WorkoutRating.none(), null)));

        int share = row.indexOf("session-share");
        int charts = row.indexOf("last-session-charts");
        int x = row.indexOf("session-delete");
        int plus = row.indexOf("has-data-plus");
        // Luca, 13/10, sul mock: un riquadro vuoto davanti a condividi, dove vanno i grafici senza «+».
        assertThat(charts).as("i grafici, per primi").isPositive();
        assertThat(share).as("poi condividi").isGreaterThan(charts);
        assertThat(plus).as("e per ultimi i grafici con il «+»").isGreaterThan(share);
        assertThat(x).as("e la X dopo, sorella della riga").isGreaterThan(plus);
        assertThat(row.indexOf("class=\"record-open\"")).as("tutti dopo il nome").isLessThan(charts);
    }

    @Test
    @DisplayName("l'icona dei grafici porta a detailsHref, quella con il «+» apre il caricamento; tutte e due hanno un nome")
    void theChartsOpenTheDetails() {
        UUID id = UUID.randomUUID();
        String row = row(TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(run(id), 4, WorkoutRating.none(), null)));

        String charts = element(row, "a", "last-session-charts");
        assertThat(charts)
                .contains("href=\"/activities/" + id + "\"")
                .contains("aria-label=\"Grafici e dettagli\"")
                .doesNotContain("data-plus")
                .as("le tre barre, disegnate: nessuna parola accanto")
                .contains("<rect");
        // E l'ultima a destra, le stesse barre con il «+» (13/10, Luca: «una senza + che porta direttamente alla
        // schermata dei grafici, una con + che apre opzioni di caricamento»): apre il foglio, o ?dati senza script.
        String plus = element(row, "a", "has-data-plus");
        assertThat(plus)
                .contains("href=\"/dashboard?dati=" + id + "#carica-" + id + "\"")
                .contains("data-sheet-open=\"carica-" + id + "\"")
                .contains("aria-label=\"Carica i dati di questo allenamento\"")
                .contains("data-plus");
        assertThat(row.indexOf("has-data-plus")).as("dopo i grafici senza «+»").isGreaterThan(row.indexOf("last-session-charts\""));
        // Il nome resta il collegamento al dettaglio, e alla stessa pagina.
        assertThat(element(row, "a", "record-open"))
                .contains("href=\"/activities/" + id + "\"")
                .contains("Corsa");
    }

    /**
     * Una seduta di palestra fatta qui porta alla pagina della seduta, quella dello storico.
     *
     * <p>Luca, 25/09, con le due schermate accanto: <i>«Palestra no, se clicco "vedi dettagli attività" mi
     * fa vedere solo un badge "palestra" e modificare la durata, mentre da storico mi fa correttamente
     * vedere tutti gli esercizi fatti»</i>. Spostata dal bottone all'icona dei grafici (27/09): la stessa
     * porta per il nome e per l'icona.
     */
    @Test
    @DisplayName("una seduta di palestra fatta qui apre la pagina della seduta, dal nome e dai grafici")
    void aGymSessionOpensItsSessionPage() {
        UUID session = UUID.randomUUID();
        ActivitySummary gym = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-09-25T15:41:00Z"),
                SportType.STRENGTH.id(), "Metabolico", 1200, null, null, null, null, null, null, null, 54,
                "IN_APP", session, null, null, null);

        String row = row(TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(gym, null, WorkoutRating.none(), 1440)));

        assertThat(element(row, "a", "last-session-charts")).contains("href=\"/sessions/" + session + "\"");
        assertThat(element(row, "a", "record-open")).contains("href=\"/sessions/" + session + "\"");
        assertThat(row).doesNotContain("href=\"/activities/" + gym.id() + "\"");
        // La riga piccola: l'ora e l'origine, «17:41 · HYBRX» (maiuscolo lo fa il foglio di stile).
        assertThat(text(element(row, "span", "record-sub"))).isEqualTo("17:41 Hybrx");
    }

    @Test
    @DisplayName("senza durata e senza distanza non c'e' condividi, e i grafici e la X restano in coda")
    void withoutFiguresThereIsNoShare() {
        UUID id = UUID.randomUUID();
        ActivitySummary bare = new ActivitySummary(id, Instant.parse("2026-09-25T09:35:00Z"),
                SportType.WALKING.id(), null, null, null, null, null, null, null, null, null, null,
                "STRAVA", null, null, null, null);

        String row = row(TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(bare, null, WorkoutRating.none(), null)));

        assertThat(row).doesNotContain("session-share");
        assertThat(row.indexOf("last-session-charts")).isPositive().isLessThan(row.indexOf("session-delete"));
    }

    /**
     * La X è l'eliminazione di prima, con la X della casa al posto della pillola rossa di Davide: lo
     * stesso modulo, la stessa conferma, il ritorno sulla home. Un doppio tocco manda la richiesta una
     * volta sola.
     */
    @Test
    @DisplayName("la X e' il modulo di prima, con la conferma, e si manda una volta sola")
    void theXIsTheDeleteItWas() {
        UUID id = UUID.randomUUID();
        String html = TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(run(id), 4, WorkoutRating.none(), null));
        String form = element(row(html), "form", "session-delete");

        assertThat(form)
                .contains("method=\"post\"")
                .contains("action=\"/activities/" + id + "/delete\"")
                .contains("name=\"back\" value=\"/dashboard\"")
                .contains("data-confirm=\"Sei sicuro di voler eliminare questo allenamento?")
                .contains("data-send-once")
                .containsPattern("<button class=\"rbtn delete-x orb-x\" type=\"submit\"\\s+aria-label=\"Elimina questo allenamento\"");
        assertThat(html)
                .as("la pillola rossa e il bottone del 25/09 non ci sono piu'")
                .doesNotContain("badge-delete")
                .doesNotContain("last-session-open")
                .doesNotContain("Vedi dettagli attività")
                .doesNotContain("badge-synced");
    }

    /**
     * <b>Il giorno prima</b>: al posto di <i>«› ALTRI 1 gio 24 set ⌄»</i> - la parola che non piaceva, e
     * una seconda freccia accanto alla data - una riga-piega: sopra, piccolo, «Il giorno prima»; sotto il
     * giorno e quanti allenamenti, contati; una freccia sola, che il foglio di stile disegna in fondo.
     */
    @Test
    @DisplayName("il giorno prima: il giorno per esteso e il conteggio, senza «altri» e senza una seconda freccia")
    void theDayBeforeIsOneFold() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        String card = TheGymCardAlwaysHasFourTilesTest.renderCard(List.of(
                new TrainingDay(LocalDate.of(2026, 9, 25), List.of(
                        new LastSessionCard(run(UUID.randomUUID()), 4, WorkoutRating.none(), null)), List.of()),
                new TrainingDay(LocalDate.of(2026, 9, 24), List.of(
                        new LastSessionCard(run(UUID.randomUUID(), "2026-09-24T09:35:00Z"), 4,
                                WorkoutRating.none(), null)), List.of())));

        Matcher summary = Pattern.compile("(?s)<summary[^>]*>(.*?)</summary>").matcher(card);
        assertThat(summary.find()).as("la piega ha la sua riga").isTrue();
        // Il punto fra il giorno e il conteggio lo scrive il foglio di stile, che a 360 lo toglie quando
        // il conteggio va a capo (TheLastSessionTakesAFingerTest).
        assertThat(text(summary.group(1))).isEqualTo("Il giorno prima Giovedì 24 settembre 1 attività");
        assertThat(summary.group(1))
                .as("una freccia sola, quella del foglio di stile: nessun segno nel markup")
                .doesNotContain("<svg")
                .doesNotContain("mark");
        assertThat(card).doesNotContain("Altri 1");

        // Dentro, le righe del giorno prima dicono anche il giorno; quelle in cima no.
        String inside = card.substring(card.indexOf("</summary>"), card.indexOf("</details>"));
        String outside = card.substring(0, card.indexOf("<details"));
        assertThat(text(element(inside, "span", "record-sub"))).isEqualTo("24 set 11:35 Strava");
        assertThat(text(element(outside, "span", "record-sub"))).isEqualTo("11:35 Strava");
        assertThat(inside).as("e in fondo lo storico intero").contains("href=\"/sessions\"");
    }

    @Test
    @DisplayName("due allenamenti il giorno prima: «2 attività» (dal 04/10 il giorno può avere anche una gara)")
    void twoWorkoutsAreCounted() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        LastSessionCard one = new LastSessionCard(run(UUID.randomUUID()), 4, WorkoutRating.none(), null);
        String card = TheGymCardAlwaysHasFourTilesTest.renderCard(List.of(
                new TrainingDay(LocalDate.of(2026, 9, 25), List.of(one), List.of()),
                new TrainingDay(LocalDate.of(2026, 9, 23), List.of(
                        new LastSessionCard(run(UUID.randomUUID(), "2026-09-23T17:00:00Z"), 4,
                                WorkoutRating.none(), null),
                        new LastSessionCard(run(UUID.randomUUID(), "2026-09-23T07:00:00Z"), 4,
                                WorkoutRating.none(), null)), List.of())));

        Matcher summary = Pattern.compile("(?s)<summary[^>]*>(.*?)</summary>").matcher(card);
        assertThat(summary.find()).isTrue();
        assertThat(text(summary.group(1))).endsWith("Mercoledì 23 settembre 2 attività");
    }

    /** La riga in cima al blocco: dal suo tag d'apertura alla chiusura del div. */
    private static String row(String html) {
        int start = html.indexOf("<div class=\"record-tile last-session-row\">");
        assertThat(start).as("la riga della casa in cima al blocco").isGreaterThanOrEqualTo(0);
        int metrics = html.indexOf("<ul class=\"metric-grid\"", start);
        return html.substring(start, metrics);
    }

    /**
     * Il primo elemento con quella classe, dall'apertura alla SUA chiusura: contando quelli dello stesso
     * tag annidati dentro, perche' la riga piccola e' uno span di span.
     */
    private static String element(String html, String tag, String cls) {
        Matcher m = Pattern.compile("<" + tag + "\\b[^>]*class=\"[^\"]*\\b" + Pattern.quote(cls)
                + "\\b[^\"]*\"[^>]*>").matcher(html);
        assertThat(m.find()).as("<%s class=%s>", tag, cls).isTrue();
        Matcher tags = Pattern.compile("<(/?)" + tag + "\\b[^>]*>").matcher(html);
        int depth = 0;
        tags.region(m.start(), html.length());
        while (tags.find()) {
            depth += tags.group(1).isEmpty() ? 1 : -1;
            if (depth == 0) {
                return html.substring(m.start(), tags.end());
            }
        }
        throw new AssertionError("<" + tag + " class=" + cls + "> non si chiude");
    }

    private static String text(String html) {
        return html.replaceAll("(?s)<[^>]+>", " ").replaceAll("\\s+", " ").strip();
    }

    private static ActivitySummary run(UUID id) {
        return run(id, "2026-09-25T09:35:00Z");
    }

    private static ActivitySummary run(UUID id, String start) {
        return new ActivitySummary(id, Instant.parse(start),
                SportType.RUNNING.id(), null, 1739, 6010.0, 289.3, 158, 171, 62.0, 89, 400, 540,
                "STRAVA", null, null, null, null);
    }
}
