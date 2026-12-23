package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Lo storico allenamenti, {@code /sessions}, reso con il controller vero ({@link HistoryPages}).
 *
 * <p>Dal 26/09 è la schermata 09 del mock dove le richieste scritte non dicono altro (taglio 5,
 * DECISIONI 2026-09-26 (9)): la testata con il titolo e una riga, il «+» sotto, le righe della casa -
 * il segno da 40 nell'accento, il nome, la riga piccola con la data e il record, la cifra a destra - e
 * i due comandi, condividi e la X, in una colonna sorella del collegamento, come l'agenda e le gare.
 * Condividi resta sulla riga per richiesta (<i>«rimetti l'icona anche nello storico allenamenti»</i>),
 * la X anche (<i>«stesse logiche di penna X e + anche in storico allenamenti»</i>), contro il mock.
 */
class TheHistoryRowsTest {

    /**
     * <b>«Attività eliminata.» non si vedeva mai</b> (taglio 5, D5): {@code ActivityController.delete}
     * la metteva in flash e rimandava allo storico, che non disegnava {@code successKey}. Dal 20/11 l'eliminazione passa
     * dal Cestino, e la frase è quella del Cestino, con «Ripristina», disegnata dal layout su ogni pagina a cui si torna.
     * Il giro intero: l'eliminazione per HTTP, il suo flash, lo storico reso intero - layout compreso - con quel flash.
     */
    @Test
    @DisplayName("eliminata un'attivita', lo storico lo dice, con «Ripristina»")
    void aDeletedActivitySaysSo() throws Exception {
        ActivityPages.Server server = new ActivityPages.Server();
        var run = ActivityPages.corsa();
        MvcResult deleted = server.mvc.perform(post("/activities/" + run.id() + "/delete")).andReturn();
        assertThat(deleted.getResponse().getRedirectedUrl()).isEqualTo("/sessions");
        assertThat((Map<String, Object>) deleted.getFlashMap()).containsEntry("trashedId", ActivityPages.Server.KEPT);

        // Il pezzo del layout che la disegna sopra a ogni pagina, con il flash del rimando nel modello.
        String page = TemplatePages.view("layout :: trashKept", new java.util.HashMap<>(deleted.getFlashMap()));

        assertThat(TemplatePages.element(page, "class=\"card trash-kept\""))
                .as("un avviso che si legge, con il ruolo che lo fa leggere")
                .contains("role=\"status\"").contains("Eliminato. Per 30 giorni lo ritrovi nel Cestino.")
                .contains("action=\"/cestino/" + ActivityPages.Server.KEPT + "/ripristina\"");
        // It stayed on screen across every page of the bar, which swaps only <main> (23/12, Luca: «rimane a oltranza, metti
        // un comando "ho capito" che lo chiude").
        assertThat(TemplatePages.element(page, "class=\"card trash-kept\""))
                .contains("data-trash-dismiss").contains("Ho capito");
        assertThat(ScriptSource.code(ScriptSource.APP)).contains("[data-trash-dismiss]");
        assertThat(TemplatePages.view("layout :: trashKept", Map.of()))
                .as("e senza niente da dire, niente avviso").doesNotContain("trash-kept\"");
    }

    @Test
    @DisplayName("la testata e' il titolo e una riga, fuori da ogni carta, e il «+» sta sotto")
    void theHeadIsATitleAndOneLine() {
        String page = HistoryPages.render(new HistoryPages.Server().list(HistoryPages.giulia()));

        String head = TemplatePages.element(page, "<header class=\"page-top\"");
        assertThat(head).contains("<h1 class=\"page-title\">Storico allenamenti</h1>")
                .doesNotContain("class=\"muted\"");
        assertThat(page).as("niente carta di testata con il paragrafo e «Schede»")
                .doesNotContain("card-top").doesNotContain("link-more");

        String commands = TemplatePages.element(page, "class=\"history-commands\"");
        assertThat(commands).as("il «+» e' un collegamento: senza script il server apre il foglio")
                .containsPattern("<a class=\"manual-entry-open\" href=\"/sessions\\?inserisci=true\""
                        + " data-sheet-open=\"manual-sheet\">")
                .contains("manual-entry-plus");
        assertThat(page.indexOf("class=\"history-commands\""))
                .as("sotto la testata e sopra l'elenco (il bottone principale nel flusso, sotto il titolo)")
                .isGreaterThan(page.indexOf("</header>"))
                .isLessThan(page.indexOf("id=\"workout-history\""));
    }

    @Test
    @DisplayName("ogni riga e' la riga della casa: il segno da 40, il nome, la riga piccola, la cifra, i comandi accanto")
    void everyRowIsTheHouseRow() {
        List<app.myono.dto.HistoryRow> rows = HistoryPages.giulia();
        String page = HistoryPages.render(new HistoryPages.Server().list(rows));

        List<String> tiles = tiles(page);
        assertThat(tiles).hasSize(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            app.myono.dto.HistoryRow row = rows.get(i);
            String tile = tiles.get(i);
            String link = TemplatePages.element(tile, "class=\"record-open\"");
            assertThat(link).as("%s: il collegamento", row.label()).startsWith("<a").isNotEmpty();
            assertThat(link).as("%s: il segno da 40, nell'accento, con la sagoma della disciplina", row.label())
                    .containsPattern("<span class=\"record-ico sport-ink\" data-sport=\"" + row.sportSuffix() + "\">");
            assertThat(link).as("%s: niente segno da 22 dentro al nome", row.label())
                    .doesNotContain("history-tile-ico");
            assertThat(link).as("%s: i comandi stanno fuori dal collegamento", row.label())
                    .doesNotContain("history-tools").doesNotContain("<button").doesNotContain("<form");
            String tools = TemplatePages.element(tile, "class=\"history-tools\"");
            assertThat(tile.indexOf("class=\"history-tools\""))
                    .as("%s: la colonna dei comandi, sorella e dopo il collegamento", row.label())
                    .isGreaterThan(tile.indexOf("</a>"));
            boolean share = !row.inProgress() && (row.durationMin() != null || row.distanceKm() != null);
            assertThat(tools.contains("history-share"))
                    .as("%s: condividi dove c'e' una durata o una distanza e la seduta non e' aperta", row.label())
                    .isEqualTo(share);
            if (share) {
                assertThat(TemplatePages.element(tools, "history-share"))
                        .as("%s: condividi non eredita «find button» dall'elenco (un errore in console a ogni tocco)", row.label())
                        .contains("hx-disabled-elt=\"this\"");
            }
            assertThat(tools.contains("history-delete"))
                    .as("%s: la X solo su una seduta di palestra", row.label()).isEqualTo(row.isGym());
            // Quello che la colonna ha lo dice la riga al foglio di stile: dove un comando manca, il
            // posto lo prende il collegamento (o condividi), e la cifra resta in colonna (D1).
            String open = tile.substring(0, tile.indexOf('>'));
            assertThat(open.contains("history-no-share")).as("%s: la riga dice se ha condividi", row.label())
                    .isEqualTo(!share);
            assertThat(open.contains("history-no-x")).as("%s: la riga dice se ha la X", row.label())
                    .isEqualTo(!row.isGym());
            if (row.inProgress()) {
                assertThat(link).contains("record-state history-open").contains("In corso");
            }
        }
    }

    /**
     * <b>Il record si vede sul telefono</b> (verifica delle regole, M1). Era nella riga piccola dopo il
     * giorno e l'ora, intero o niente, e a 360 e a 390 non c'era mai: tre posti dicevano che si leggeva
     * aprendo l'allenamento, e la pagina dell'attivita' non lo mostrava. Ora, sulla riga con un record,
     * il record prende il posto dell'ora: prima la coppa con la parola - <i>«mai la coppa da sola»</i> -
     * e poi il giorno, che c'e' intero o non c'e'. La distanza la dice la cifra della stessa riga.
     */
    @Test
    @DisplayName("sulla riga con un record, il record al posto dell'ora; sulle altre il giorno e l'ora")
    void theRecordTakesThePlaceOfTheHour() {
        List<String> tiles = tiles(HistoryPages.render(new HistoryPages.Server().list(HistoryPages.giulia())));

        String sub = TemplatePages.element(tiles.get(1), "class=\"record-sub history-sub\"");
        String record = TemplatePages.element(sub, "class=\"history-pb\"");
        assertThat(record).as("la coppa con la parola").contains("<svg").contains(">Record<")
                .as("e la frase intera dove un dito si appoggia").contains("title=\"I tuoi 10 km più veloci\"");
        assertThat(sub.indexOf("history-pb")).as("prima il record, poi il giorno")
                .isLessThan(sub.indexOf("history-day"));
        assertThat(TemplatePages.element(sub, "history-day")).contains(">24/09<");
        assertThat(sub).as("l'ora no: il record ne prende il posto").doesNotContain("09:10");

        String plain = TemplatePages.element(tiles.get(0), "class=\"record-sub history-sub\"");
        assertThat(plain).as("una riga senza record: il giorno e l'ora").contains(">26/09 18:00<")
                .doesNotContain("history-pb");
    }

    /**
     * <b>Le calorie sotto la cifra</b> (15/11, Luca: <i>«La pagina cosa hai fatto, la registrazione dal vivo, lo storico,
     * sì, fagli mostrare le calorie»</i>): nella stessa colonna della cifra, cosi' il bordo destro resta lo stesso su ogni
     * riga. Senza calorie, con zero o su una seduta aperta non c'e' niente: mai «0 kcal».
     */
    @Test
    @DisplayName("le calorie stanno sotto la cifra, dentro la sua colonna; senza, con zero o aperta, niente")
    void theCaloriesSitUnderTheFigure() {
        java.time.Instant day = java.time.Instant.parse("2026-09-24T07:10:00Z");
        app.myono.dto.HistoryRow run = HistoryPages.corsa("Corsa", day, 8.0, 45);
        app.myono.dto.HistoryRow withKcal = new app.myono.dto.HistoryRow(run.kind(), run.id(), run.when(), run.label(),
                run.sport(), run.distanceKm(), run.durationMin(), run.paceSecondsPerKm(), null, null, false, null,
                run.workoutId(), 655);
        app.myono.dto.HistoryRow moto = HistoryPages.altro("Motocross", day.minusSeconds(86_400), 90);
        app.myono.dto.HistoryRow zero = new app.myono.dto.HistoryRow(moto.kind(), moto.id(), moto.when(), moto.label(),
                moto.sport(), null, 90, null, null, null, false, null, moto.workoutId(), 0);

        List<String> tiles = tiles(HistoryPages.render(new HistoryPages.Server().list(List.of(withKcal, zero,
                HistoryPages.aperta("Forza B", day.minusSeconds(3 * 86_400))))));

        assertThat(TemplatePages.element(tiles.get(0), "<span class=\"record-time history-with-kcal\""))
                .contains("8,0 km").contains("<small class=\"history-kcal\">655 kcal</small>");
        assertThat(tiles.get(1)).as("zero non si scrive").doesNotContain("kcal").contains("90 min");
        assertThat(tiles.get(2)).as("una seduta aperta ha lo stato, non le calorie").doesNotContain("kcal");
    }

    private static List<String> tiles(String page) {
        List<String> tiles = new java.util.ArrayList<>();
        Matcher m = Pattern.compile("<li class=\"record-tile history-tile[\" ]").matcher(page);
        while (m.find()) {
            tiles.add(TemplatePages.whole(page, m.start()));
        }
        return tiles;
    }
}
