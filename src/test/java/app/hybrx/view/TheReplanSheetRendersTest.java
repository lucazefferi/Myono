package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AdaptedWeek;
import app.hybrx.dto.WeekRequest;
import app.hybrx.model.SportType;
import app.hybrx.service.AdaptedWeekService;

/**
 * «Ripianifica la settimana» (Luca, 30/10): il comando sotto la settimana della home, e il foglio di Attività programmate con
 * la casella, l'anteprima con le frecce - la stessa carta degli orari - e i campi nascosti che «Applica» rimanda.
 */
class TheReplanSheetRendersTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 26);
    private static final UUID LONG_RUN = UUID.randomUUID();

    /** Il lungo da sabato a domenica, perché sabato non può. */
    private static AdaptedWeek longRunToSunday() {
        AdaptedWeek.Item longRun = new AdaptedWeek.Item(SportType.RUNNING, new BigDecimal("18"), 110, "c0", false, false);
        List<AdaptedWeek.Day> plan = new ArrayList<>();
        List<AdaptedWeek.Day> adapted = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate date = MONDAY.plusDays(col);
            plan.add(new AdaptedWeek.Day(col, date, col == 5 ? List.of(longRun) : List.of(), col == 5 ? "c0" : null,
                    col == 5 ? "0" : ""));
            adapted.add(new AdaptedWeek.Day(col, date, col == 6 ? List.of(longRun) : List.of(), col == 6 ? "c0" : null,
                    col >= 5 ? "0" : "", col == 5));
        }
        return new AdaptedWeek(MONDAY, plan, adapted, List.of(new AdaptedWeek.Change(0, AdaptedWeek.Op.MOVE, 5, 6, "c0",
                "Il lungo · 18 km", "Da sabato a domenica. Sabato non puoi, me l'hai detto.")), "abc123");
    }

    private static String sheet(Map<String, Object> extra) {
        String page = AgendaPages.planned(model -> {
            model.put("openSheet", "replan");
            model.put("replanMonday", MONDAY);
            model.putIfAbsent("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
            model.putAll(extra);
        });
        int start = page.indexOf("<dialog class=\"checkin-dialog replan-sheet\"");
        return page.substring(start, page.indexOf("</dialog>", start));
    }

    @Test
    @DisplayName("aperto, senza anteprima: la settimana nell'occhiello, la casella con il suo tetto, «Mostra l'anteprima»")
    void theEmptySheet() {
        String sheet = sheet(Map.of());

        assertThat(sheet).contains("open=\"open\"").contains("data-sheet-autoopen-drop=\"ripianifica\"")
                .contains("Questa settimana · 26 ott – 1 nov").contains("Ripianifica la settimana")
                .contains("action=\"/planned/ripianifica\"").contains("name=\"testo\"")
                .contains("maxlength=\"" + app.hybrx.dto.TextLimits.WEEK_REQUEST + "\"")
                .contains("Mostra l&#39;anteprima").doesNotContain("Applica").doesNotContain("??");
    }

    @Test
    @DisplayName("con l'anteprima: le due file con la freccia, le parole rimaste, l'elenco nei campi nascosti, «Applica»")
    void thePreview() {
        WeekRequest request = new WeekRequest(Set.of(MONDAY.plusDays(5)), LONG_RUN, MONDAY.plusDays(6),
                Map.of(MONDAY.plusDays(4), 45));
        String sheet = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));

        assertThat(sheet).contains(">Sabato sono via</textarea>").contains("class=\"card adapt-card replan-preview\"")
                .contains("data-adapt").containsPattern("<path class=\"adapt-arc is-c0\"")
                .contains("Sabato non puoi, me l&#39;hai detto.").contains("1 spostata")
                .contains("action=\"/planned/ripianifica/applica\"")
                .contains("name=\"visto\" value=\"abc123\"")
                .contains("name=\"cannot\" value=\"2026-10-31\"")
                .contains("name=\"sposta\" value=\"" + LONG_RUN + "\"").contains("name=\"il\" value=\"2026-11-01\"")
                .contains("name=\"minuti\" value=\"2026-10-30:45\"")
                .contains(">Rileggi<").contains(">Applica<").doesNotContain("Mostra l&#39;anteprima");
        assertThat(sheet).as("«riposo» solo sul giorno in cui non può").containsOnlyOnce(">riposo<");
    }

    @Test
    @DisplayName("nessuna settimana tiene le regole: la frase, e niente «Applica»")
    void notPossible() {
        String sheet = sheet(Map.of("replanText", "tutti i giorni no", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), null, null, Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), false)));

        assertThat(sheet).contains("non trovo una settimana che tenga le tue regole").doesNotContain("adapt-arc")
                .doesNotContain(">Applica<");
    }

    @Test
    @DisplayName("la home: «Ripianifica la settimana» sotto le colonne, prima della gara, porta al foglio")
    void theHomeCommand() throws Exception {
        String home = new HomePages().render(Map.of());

        assertThat(home).contains("class=\"btn btn-secondary week-replan\"")
                .contains("href=\"/planned?ripianifica=#ripianifica\"").contains("Ripianifica la settimana");
        assertThat(home.indexOf("week-replan")).as("prima delle date segnate")
                .isLessThan(home.indexOf("id=\"date-segnate\""));
    }
}
