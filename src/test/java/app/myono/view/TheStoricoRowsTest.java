package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteEvent;
import app.myono.model.AthleteInjury;
import app.myono.model.EventKind;
import app.myono.model.RecordArea;

/**
 * Le tre pagine dello storico sono le pagine 19, 20 e 21 del mock, dove le richieste scritte non dicono
 * altro (taglio 8, 27/09): la testata con una riga, il comando sotto, le righe della casa.
 *
 * <p>Rese con i controller veri e i servizi veri ({@link HistoryPages.Storico}): i dati sono quelli
 * dell'app di prova, Giulia, con i casi che contano - una gara senza tempo e una con, un test, una gara
 * di un altro anno, un infortunio aperto e uno guarito, i carichi con i decimali.
 */
class TheStoricoRowsTest {

    @Test
    @DisplayName("le gare: la testata, «Fissa una gara o un evento» sotto, e la riga delle date di /programma")
    void theRaces() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent bergamo = storico.race("Mezza di Bergamo", 35);
        AthleteEvent verona = storico.race("Mezza di Verona", 70);
        storico.resultOf(verona, 6420, new BigDecimal("21100.0"));
        storico.marked("Test 5000", 12, EventKind.TEST);
        storico.race("Maratona di Reggio Emilia", 300);
        String page = storico.render(storico.get("/storico/gare"));

        assertThat(page).contains("<header class=\"page-top\">")
                .as("il comando sotto la testata, prima dell'elenco, con il nome della home")
                .containsPattern("(?s)<header class=\"page-top\">.*<div class=\"history-commands\">.*"
                        + "Fissa una gara o un evento.*id=\"elenco\"")
                .doesNotContain("Aggiungi una gara, evento o obiettivo");
        String bergamoRow = rowOf(page, "Mezza di Bergamo");
        assertThat(bergamoRow).as("la casella del giorno a sinistra").contains("record-ico record-ico-day")
                .contains(">22<").contains(">AGO<")
                .as("e il foglio di quella gara, per id").contains("id=\"race-" + bergamo.getId() + "\"");
        assertThat(bergamoRow).as("il tipo sempre, poi quanto e' passato, e in coda «Com'e' andata?»")
                .containsPattern("event-row-kind[^>]*>Gara<")
                .containsPattern("event-row-away[^>]*>35 giorni fa<")
                .containsPattern("event-row-end event-row-edit[^>]*>Com&#39;è andata\\?<");
        assertThat(rowOf(page, "Mezza di Verona")).as("con il tempo, in coda e nel colore del testo")
                .containsPattern("event-row-end event-row-time[^>]*>1:47:00<")
                .doesNotContain("andata?");
        assertThat(rowOf(page, "Test 5000")).containsPattern("event-row-kind[^>]*>Test<");
        assertThat(rowOf(page, "Maratona di Reggio Emilia")).as("l'anno nella casella quando non e' quest'anno")
                .contains(">2025<");
    }

    @Test
    @DisplayName("gli infortuni: l'etichetta e la data nella riga piccola, i giorni a destra, mai «risolto» su un aperto")
    void theInjuries() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteInjury knee = storico.injury("Fastidio al ginocchio destro", 13, null);
        storico.injury("Fascite plantare sinistra", 121, 71);
        storico.injury("Spalla", 500, 420);
        String page = storico.render(storico.get("/storico/infortuni"));

        assertThat(page).contains("<header class=\"page-top\">")
                .containsPattern("(?s)<div class=\"history-commands\">.*Aggiungi dolore o infortunio.*id=\"elenco\"");
        String open = rowOf(page, "Fastidio al ginocchio destro");
        assertThat(open).contains("injury-open-row")
                .containsPattern("injury-when[^>]*>da 13 SET<")
                .as("l'etichetta al posto di «ancora aperto», che dice gia' «da 13 SET» (26/10)")
                .containsPattern("injury-tag is-injury\"[^>]*>Infortunio<")
                .containsPattern("injury-days[^>]*>\\s*13<small>giorni</small>");
        assertThat(TemplatePages.element(open, "class=\"record-open\""))
                .as("la riga, non il foglio: *«quel risolto scritto li' non ha senso»*")
                .doesNotContain("risolt").doesNotContain("guarit").doesNotContain("ancora aperto");
        assertThat(rowOf(page, "Fascite plantare sinistra")).contains("injury-healed")
                .as("il guarito: l'etichetta quieta e il giorno in cui e' guarito; quanto e' durato lo dice la cifra")
                .contains("injury-tag is-injury is-healed").containsPattern("injury-when[^>]*>→ 17 LUG<")
                .containsPattern(">\\s*50<small>giorni</small>");
        assertThat(rowOf(page, "Spalla")).as("un altro anno: l'anno una volta sola")
                .containsPattern("injury-when[^>]*>→ 2 AGO 2025<");
        assertThat(page).as("la X chiede con le sue parole")
                .contains("data-confirm-yes=\"Sì, toglilo\"").contains("data-confirm-no=\"No, tienilo\"");
        assertThat(knee.days(HistoryPages.TODAY)).isEqualTo(13);
        AthleteInjury later = storico.injury("Domani", -1, null);
        assertThat(later.days(HistoryPages.TODAY)).as("un inizio nel futuro conta zero, non meno uno").isZero();
    }

    @Test
    @DisplayName("i record: le carte restano, il comando sotto la testata, il carico con la virgola")
    void theRecords() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.lifted("Affondi con manubri", "16.5", 3);
        storico.written(RecordArea.GYM, "Panca piana", "62.5");
        storico.written(RecordArea.SWIM, "1500 in vasca", "1500.5");
        String page = storico.render(storico.get("/storico/record", "aperta", "gym"));

        assertThat(page).contains("<header class=\"page-top\">")
                .containsPattern("(?s)<div class=\"history-commands\">.*Aggiungi un record a mano.*record-card")
                .as("le carte chiuse restano: la richiesta scritta vince sui segmenti del mock")
                .contains("record-card-count");
        assertThat(rowOf(page, "Affondi con manubri")).contains("record-tile pr-row")
                .containsPattern("record-time[^>]*>16,5 kg<");
        assertThat(rowOf(page, "Panca piana")).containsPattern("record-time[^>]*>62,5 kg<");
        assertThat(rowOf(page, "1500 in vasca")).containsPattern("record-time[^>]*>1500,5 m<");
        assertThat(page).as("e nel campo, come si legge").containsPattern("name=\"load\"[^>]*value=\"62,5\"");
    }

    /**
     * <b>La distanza e il dislivello di un risultato con la virgola</b>, sulla riga e nei campi (verifica col dito
     * del taglio 8, 27/09): si leggevano «5.5 KM», «21.1» e «120.5», accanto al «62,5 kg» dei record - la virgola
     * della casa (Luca, 26/09: <i>«virgola ok»</i>). Il server legge tutte e due, quindi salvare senza toccare
     * non cambia niente.
     */
    @Test
    @DisplayName("il risultato: la distanza e il dislivello con la virgola, sulla riga e nei campi")
    void aResultReadsWithTheComma() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent trail = storico.race("Trail del Garda", 35);
        storico.resultOf(trail, null, new BigDecimal("5500.0"), null, new BigDecimal("120.5"));
        String page = storico.render(storico.get("/storico/gare"));

        String row = rowOf(page, "Trail del Garda");
        assertThat(TemplatePages.element(row, "class=\"record-open\""))
                .containsPattern("event-row-time[^>]*>5,5 km<").doesNotContain("5.5");
        assertThat(row).containsPattern("name=\"distanceKm\"[^>]*value=\"5,5\"")
                .containsPattern("name=\"elevation\"[^>]*value=\"120,5\"");
    }

    @Test
    @DisplayName("e sulla riga di «Gare, eventi e obiettivi» la distanza con la virgola")
    void theProgrammeRowReadsWithTheCommaToo() {
        java.util.UUID id = java.util.UUID.randomUUID();
        var race = new app.myono.dto.AthleteEventView(id, HistoryPages.TODAY.minusDays(10), EventKind.RACE,
                "Trail del Garda", null, app.myono.model.SportType.RUNNING, -10, null, null, null, false);
        String page = TheProgrammePageRendersTest.renderWith(java.util.Map.of("races", java.util.List.of(race),
                "results", java.util.Map.of(id, new app.myono.dto.ResultView(null, new BigDecimal("5.5"), null,
                        null, null))));

        assertThat(rowOf(page, "Trail del Garda")).containsPattern("event-row-time[^>]*>5,5 km<");
    }

    /** La riga (il suo {@code <li>}) che contiene questo nome. */
    static String rowOf(String page, String name) {
        int at = page.indexOf(">" + name + "<");
        assertThat(at).as("la riga di %s", name).isPositive();
        Matcher li = Pattern.compile("<li class=\"record-tile").matcher(page);
        int start = -1;
        while (li.find() && li.start() < at) {
            start = li.start();
        }
        return TemplatePages.whole(page, start);
    }
}
