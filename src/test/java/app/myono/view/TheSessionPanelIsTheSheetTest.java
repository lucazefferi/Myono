package app.myono.view;

import static app.myono.view.AgendaPages.LUNEDI;
import static app.myono.view.AgendaPages.OGGI;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * <b>La scheda di una seduta è un pannello nella pagina, fatto di caselle</b> (06/10).
 *
 * <p>Il pannello resta quello del 26/09: il cerchio è l'etichetta di un radio, la testata ha il giorno e la X, e
 * sta sotto la settimana, che resta viva mentre è aperto - <i>«la icona della seduta che sto modificando si deve
 * evidenziare nella settimana»</i>. Dentro, dal 06/10, non ci sono più la tendina dei giorni con «Sposta» e la piega
 * «Modifica»: sei caselle - giorno, ora, disciplina, quello che la disciplina chiede, durata e nota - e ognuna apre
 * il suo foglio dal basso (Luca, 06/10, sul mock: <i>«fai la prima a caselle»</i>). Il giorno si sceglieva in due
 * posti, la tendina e il campo «Giorno» della piega, i campi avevano due aspetti diversi, e la frase in fondo era
 * tagliata dal binario della piega.
 *
 * <p>Le richieste che il pannello tiene ancora, con le loro parole:
 * <ul>
 *   <li><i>«comandi salta, elimina e chiudi editor»</i>: chiudere è la X della testata, fuori dalla fila dei
 *       comandi che agiscono;</li>
 *   <li><i>«quando apro un'attività deve dirmi cosa è previsto nell'allenamento»</i>: la nota è la casella larga,
 *       intera, e non una casella tagliata con i puntini;</li>
 *   <li>S-168: una seduta fatta non si sposta e non si modifica - le sue caselle si leggono e non aprono niente.</li>
 * </ul>
 * <i>«Sposta, salta ed elimina sulla stessa riga»</i> (Luca, 14/09) e la frase <i>«una seduta alla volta»</i> sono
 * state sostituite dalle caselle il 06/10, con il mock approvato (DECISIONI 2026-10-06 (26)).
 */
class TheSessionPanelIsTheSheetTest {

    private static final PlannedSessionView GIOVEDI = AgendaPages.alle(AgendaPages.seduta(
            LUNEDI.plusDays(3), SportType.RUNNING, new BigDecimal("8.0"), (short) 45,
            "Ripetute 6x1000", PlannedStatus.PLANNED), LocalTime.of(18, 30));
    private static final PlannedSessionView OGGI_FATTA = new PlannedSessionView(
            UUID.randomUUID(), SportType.RUNNING, OGGI, null, new BigDecimal("8.0"),
            (short) 45, null, null, null, PlannedStatus.DONE, new BigDecimal("7.2"), 52);
    private static final PlannedSessionView VENERDI_SALTATA = AgendaPages.seduta(
            LUNEDI.plusDays(4), SportType.STRENGTH, null, (short) 60, null, PlannedStatus.SKIPPED);
    private static final PlannedSessionView LUNEDI_PASSATA = AgendaPages.corsa(LUNEDI);
    private static final UUID GAMBE = UUID.randomUUID();
    private static final PlannedSessionView SABATO_GAMBE = new PlannedSessionView(UUID.randomUUID(),
            SportType.STRENGTH, LUNEDI.plusDays(5), null, null, null, GAMBE, "Gambe", null,
            PlannedStatus.PLANNED, null, null);
    private static final PlannedSessionView DOMENICA_HYROX = new PlannedSessionView(UUID.randomUUID(),
            SportType.HYROX, LUNEDI.plusDays(6), null, null, (short) 60, null, null, null,
            PlannedStatus.PLANNED, null, null, null, null, (short) 4);

    private static String page() {
        return AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(
                    GIOVEDI, OGGI_FATTA, VENERDI_SALTATA, LUNEDI_PASSATA, SABATO_GAMBE, DOMENICA_HYROX));
            model.put("plans", List.of(new TrainingPlanView(GAMBE, "Gambe", null, List.of(), 0)));
        });
    }

    private static String panel(String page, PlannedSessionView session) {
        return AgendaPages.element(page, "id=\"seduta-" + session.id() + "\"");
    }

    private static String sheet(String page, String which, PlannedSessionView session) {
        return AgendaPages.element(page, "id=\"" + which + "-" + session.id() + "\"");
    }

    /** Le caselle del pannello, ognuna come «ETICHETTA=valore»; la nota scritta non ha etichetta (08/10) e si legge «Nota=...». */
    private static List<String> cells(String panel) {
        return Pattern.compile("(?:<span class=\"agenda-cell-label\">([^<]*)</span>\\s*)?"
                        + "<span class=\"agenda-cell-value\">([^<]*)</span>")
                .matcher(panel).results()
                .map(found -> (found.group(1) == null ? "Nota" : found.group(1)) + "=" + found.group(2)).toList();
    }

    /** I tag di una casella: il collegamento o il blocco che la disegna, fino al primo {@code >}. */
    private static List<String> cellTags(String panel) {
        return Pattern.compile("<(?:a|div) class=\"agenda-cell\\b[^>]*>").matcher(panel).results()
                .map(MatchResult::group).toList();
    }

    @Test
    @DisplayName("il cerchio resta l'etichetta del radio, e il pannello è nella pagina, non un foglio modale")
    void theCircleStaysTheLabelOfItsPanel() {
        String page = page();

        assertThat(page)
                .as("il cerchio: lo stesso elemento di prima, che il trascinamento conosce")
                .containsPattern("<label class=\"agenda-disc[^\"]*\" for=\"manage-" + GIOVEDI.id() + "\"")
                .containsPattern("<input type=\"radio\" name=\"agenda-open\" class=\"agenda-manage-toggle\""
                        + "\\s+id=\"manage-" + GIOVEDI.id() + "\"");
        String panel = panel(page, GIOVEDI);
        assertThat(panel).as("il pannello di giovedì c'è").isNotEmpty().startsWith("<div");
        assertThat(page).as("nessun <dialog> per il pannello: il velo coprirebbe il cerchio acceso")
                .doesNotContainPattern("<dialog[^>]*id=\"seduta-");
        assertThat(page).as("i giorni passati non hanno cerchio né pannello")
                .doesNotContain("id=\"seduta-" + LUNEDI_PASSATA.id() + "\"");
    }

    @Test
    @DisplayName("la testata dice il giorno e l'ora, il titolo dice cos'è, e la X chiude")
    void theHeadNamesTheDayAndCloses() {
        String panel = panel(page(), GIOVEDI);

        assertThat(panel).contains("giovedì 08/10 · 18:30").containsPattern("<h3[^>]*>Corsa</h3>");
        int x = panel.indexOf("for=\"agenda-open-none\"");
        assertThat(x).as("la X è l'etichetta del radio «nessuno»: chiude anche senza script")
                .isPositive();
        assertThat(panel.substring(panel.lastIndexOf('<', x), x)).contains("orb-x");
        assertThat(x).as("e sta in testata, prima delle caselle e dei comandi")
                .isLessThan(panel.indexOf("agenda-cells"))
                .isLessThan(panel.indexOf("agenda-panel-controls"));
        assertThat(panel.indexOf("for=\"agenda-open-none\"", x + 1))
                .as("una sola: in mezzo ai comandi sarebbe quella che si preme credendo di chiudere")
                .isNegative();
    }

    /**
     * «Inizia» è l'ultima casella di ogni seduta da fare (06/11, Davide: «Le attività programmate devono avere bottone per
     * avviare direttamente la scheda relativa»): un modulo verso {@code /planned/{id}/inizia}, che dal calendario torna al
     * calendario; su una seduta di un altro giorno chiede prima, con il giorno e il «sì» pieno, perché passa a oggi. Una
     * seduta fatta o saltata non si inizia.
     */
    @Test
    @DisplayName("«Inizia» è l'ultima casella di una seduta da fare, e su un altro giorno chiede prima")
    void aSessionToDoStartsFromItsLastCell() {
        String page = page();
        String cells = AgendaPages.element(panel(page, GIOVEDI), "class=\"agenda-cells has-note\"");
        int start = cells.indexOf("action=\"/planned/" + GIOVEDI.id() + "/inizia\"");
        assertThat(start).as("il modulo di «Inizia»").isPositive();
        assertThat(start).as("dopo l'ultima casella").isGreaterThan(cells.lastIndexOf("agenda-cell-value"));
        String form = cells.substring(start, cells.indexOf("</form>", start));
        assertThat(form).contains("name=\"da\" value=\"calendario\"").contains(">Inizia l&#39;attività<");
        if (GIOVEDI.plannedOn().equals(OGGI)) {
            assertThat(form).doesNotContain("data-confirm");
        } else {
            assertThat(form).contains("data-confirm=\"Questa seduta è di giovedì: iniziandola adesso passa a oggi.\"")
                    .contains("data-confirm-yes=\"Inizia oggi\"").contains("data-confirm-go=\"true\"");
        }
        assertThat(panel(page, OGGI_FATTA)).as("fatta").doesNotContain("/inizia\"");
        assertThat(panel(page, VENERDI_SALTATA)).as("saltata").doesNotContain("/inizia\"");
    }

    @Test
    @DisplayName("sei caselle dicono la seduta, e la nota è la casella larga, intera e per prima")
    void theCellsSayWhatItIs() {
        String panel = panel(page(), GIOVEDI);

        assertThat(cells(panel)).as("la nota, quando c'è, è la prima: dice cosa si fa (Luca, 08/10)")
                .containsExactly("Nota=Ripetute 6x1000", "Giorno=gio 08/10", "Ora=18:30", "Disciplina=Corsa",
                        "Chilometri=8 km", "Durata=45 min");
        assertThat(panel.substring(panel.lastIndexOf("<li", panel.indexOf("Ripetute 6x1000")),
                panel.indexOf("Ripetute 6x1000")))
                .as("cosa è previsto si legge intero: la casella della nota è larga")
                .containsPattern("<li class=\"[^\"]*\\bis-wide\\b");
        assertThat(panel.substring(panel.indexOf("<li class=\"is-wide\""), panel.indexOf("Ripetute 6x1000")))
                .as("la nota scritta non ha l'etichetta «Nota» (Luca, 08/10)").doesNotContain("agenda-cell-label");
        assertThat(panel).as("niente più tendina, «Sposta» e piega «Modifica» nel pannello")
                .doesNotContain("<select").doesNotContain(">Sposta<")
                .doesNotContainPattern("class=\"[^\"]*\\bplanned-edit\\b")
                .doesNotContain("Una seduta alla volta.");
    }

    /**
     * <b>Ovunque e per qualsiasi disciplina</b> (Luca, 08/10, con il foglio di una seduta fuori settimana, dove la nota era ancora in
     * fondo): la nota - cosa si fa - e' la prima casella di ogni seduta che ne ha una, qualunque sia la disciplina e qualunque sia il posto
     * che disegna le caselle. Il pannello dell'agenda, il foglio fuori settimana e la carta della home sono lo stesso frammento
     * ({@code planned-actions :: cells}): qui la prova per tutte le discipline e, sul sorgente, che la casella della nota non sia scritta
     * altrove.
     */
    @Test
    @DisplayName("the note is the first cell for every discipline, and only one fragment writes the cells")
    void theNoteComesFirstForEveryDisciplineAndEverywhere() throws Exception {
        for (SportType sport : SportType.plannable()) {
            PlannedSessionView withNote = AgendaPages.seduta(LUNEDI.plusDays(3), sport, null, (short) 45,
                    "Lungo 8 km @ 5:38", PlannedStatus.PLANNED);
            String panel = panel(AgendaPages.planned(model -> model.put("agendaWeek", AgendaPages.settimana(withNote))), withNote);
            assertThat(cells(panel)).as(sport + ": la nota per prima").isNotEmpty().first().isEqualTo("Nota=Lungo 8 km @ 5:38");
            assertThat(cells(panel)).as(sport + ": le altre sotto").hasSizeGreaterThan(3);
        }
        String source = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/templates/fragments/planned-actions.html")).replaceAll("(?s)<!--.*?-->", "");
        assertThat(source.split("planned-actions :: cell\\(\\$\\{entry}, 'nota'", -1).length - 1)
                .as("la casella della nota: due righe, entrambe dentro cells (con nota in cima, senza in fondo)").isEqualTo(2);
        for (String place : new String[] {"fragments/week-strip.html", "fragments/planned-actions.html"}) {
            String text = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/" + place));
            assertThat(text).as(place + " usa le caselle di tutti").contains("planned-actions :: cells(");
        }
    }

    /**
     * <b>Il riscaldamento e il defaticamento stanno dentro la nota, in grassetto</b> (Luca, 08/10, sulla carta aperta di «Corsa» con
     * le ripetute: «nota e informazioni sull'allenamento in grassetto»). Erano una riga sciolta e quieta sotto le caselle; ora sono sotto
     * la frase della nota, nella sua casella, e la nota e quella riga pesano 700.
     */
    @Test
    @DisplayName("warm-up and cool-down sit inside the note cell, and the note is bold")
    void theSplitIsPartOfTheNote() throws Exception {
        PlannedSessionView intervals = AgendaPages.seduta(LUNEDI.plusDays(3), SportType.RUNNING, new BigDecimal("8.0"),
                (short) 45, "Ripetute · 4×1.000 m @ 4:38 · rec 90\"", PlannedStatus.PLANNED);
        String panel = panel(AgendaPages.planned(model -> model.put("agendaWeek", AgendaPages.settimana(intervals))), intervals);

        int noteCell = panel.indexOf("<li class=\"is-wide\"");
        int split = panel.indexOf("agenda-cell-split");
        assertThat(noteCell).isGreaterThanOrEqualTo(0);
        assertThat(split).as("la riga del riscaldamento c'e', ed e' dopo l'inizio della casella della nota")
                .isGreaterThan(noteCell);
        assertThat(panel.indexOf("</li>", noteCell)).as("e prima della sua fine: dentro, non sciolta sotto le caselle")
                .isGreaterThan(split);
        assertThat(panel).contains("2 km di riscaldamento").doesNotContain("agenda-sheet-split");

        Cascade css = Cascade.app();
        var note = Cascade.chain("html", "body", "main.app-shell", "div", "ul.agenda-cells", "li.is-wide", "a.agenda-cell",
                "span.agenda-cell-value");
        var line = Cascade.chain("html", "body", "main.app-shell", "div", "ul.agenda-cells", "li.is-wide", "a.agenda-cell",
                "span.agenda-cell-split");
        // Senza grassetto dal 31/10: solo i titoli lo hanno (DA-FARE §50).
        assertThat(css.winner(note, "font-weight", Cascade.Context.PHONE).value()).as("la nota").isEqualTo("400");
        assertThat(css.winner(line, "font-weight", Cascade.Context.PHONE).value()).as("e il riscaldamento").isEqualTo("400");
    }

    @Test
    @DisplayName("quello che manca lo dice, nel colore dell'accento: l'ora da fissare, la nota da aggiungere")
    void whatIsMissingSaysSo() {
        String panel = panel(page(), SABATO_GAMBE);

        assertThat(cells(panel)).contains("Ora=Da fissare", "Nota=Aggiungi")
                .as("la durata che manca non ha una casella (Luca, 08/10: «togli durata»); si scrive dal foglio «Allenamento»")
                .noneMatch(cell -> cell.startsWith("Durata="));
        assertThat(cellTags(panel).stream().filter(tag -> tag.contains("is-missing")).count())
                .as("ora e nota").isEqualTo(2);
        assertThat(panel.substring(panel.lastIndexOf("<li", panel.indexOf(">Aggiungi<")),
                panel.indexOf(">Aggiungi<")))
                .as("una nota da aggiungere non ha niente da leggere: resta stretta")
                .doesNotContainPattern("\\bis-wide\\b");
    }

    @Test
    @DisplayName("ogni disciplina mostra quello che chiede: i km la corsa, la scheda la palestra, le stazioni Hyrox")
    void eachDisciplineShowsWhatItAsks() {
        String page = page();

        assertThat(cells(panel(page, SABATO_GAMBE))).contains("Disciplina=Palestra", "Scheda=Gambe")
                .noneMatch(cell -> cell.startsWith("Chilometri=") || cell.startsWith("Stazioni="));
        assertThat(cells(panel(page, DOMENICA_HYROX))).contains("Disciplina=Hyrox", "Stazioni=4 di 8")
                .noneMatch(cell -> cell.startsWith("Chilometri=") || cell.startsWith("Scheda="));
        assertThat(cells(panel(page, GIOVEDI)))
                .noneMatch(cell -> cell.startsWith("Scheda=") || cell.startsWith("Stazioni="));
    }

    @Test
    @DisplayName("ogni casella apre il suo foglio: con lo script per id, senza dall'indirizzo")
    void eachCellOpensItsSheet() {
        String page = page();
        String panel = panel(page, GIOVEDI);
        String id = GIOVEDI.id().toString();

        List<String> opened = cellTags(panel).stream().map(tag -> {
            var found = Pattern.compile("data-sheet-open=\"([a-z]+)-" + id + "\"").matcher(tag);
            assertThat(found.find()).as("la casella %s apre un foglio", tag).isTrue();
            assertThat(tag).as("e senza script porta all'indirizzo che lo manda aperto")
                    .contains("href=\"/planned?settimana=0&amp;mese=0&amp;pagina=0&amp;seduta=" + id + "&amp;foglio="
                            + found.group(1) + "\"");
            return found.group(1);
        }).toList();
        assertThat(opened).containsExactly("nota", "quando", "quando", "allenamento", "allenamento", "allenamento");
        for (String which : List.of("quando", "allenamento", "nota")) {
            assertThat(sheet(page, which, GIOVEDI)).as("il foglio %s c'è, ed è un foglio dal basso", which)
                    .startsWith("<dialog class=\"checkin-dialog");
        }
    }

    /**
     * Un foglio rimanda la seduta intera a {@code edit}, come faceva la piega «Modifica»: un campo che mancasse la
     * cancellerebbe. Quelli che il foglio non mostra viaggiano nascosti, con i valori della seduta; e il giorno parte
     * una volta sola - le pastiglie hanno {@code form=} verso un modulo che non c'è.
     */
    @Test
    @DisplayName("ogni foglio manda la seduta intera, una volta, a «Modifica»")
    void everySheetSendsTheWholeSession() {
        String page = page();

        for (String which : List.of("quando", "allenamento", "nota")) {
            String form = AgendaPages.element(sheet(page, which, GIOVEDI), "<form");
            assertThat(form).as(which).contains("action=\"/planned/" + GIOVEDI.id() + "\"");
            // Una scelta a radio (le tessere della disciplina, 08/12) e' un campo: parte solo quella spuntata.
            List<String> radios = new java.util.ArrayList<>();
            List<String> sent = Pattern.compile("<(?:input|select|textarea)\\b[^>]*>").matcher(form).results()
                    .map(MatchResult::group)
                    .filter(tag -> !Pattern.compile("(?<![\\w:-])form=\"").matcher(tag).find())
                    .flatMap(tag -> Pattern.compile("\\sname=\"([^\"]+)\"").matcher(tag).results()
                            .map(found -> found.group(1))
                            .filter(name -> !tag.contains("type=\"radio\"") || !radios.contains(name) && radios.add(name)))
                    .filter(name -> !name.equals("_csrf"))
                    .sorted().toList();
            assertThat(sent).as("%s: ogni campo di edit, una volta", which).containsExactly(
                    "day", "distanceKm", "durationMin", "note", "planId", "sport", "sportName", "stations", "time");
        }
        String nota = sheet(page, "nota", GIOVEDI);
        assertThat(nota).as("nascosti, con i valori della seduta")
                .containsPattern("<input type=\"hidden\" name=\"day\" value=\"" + GIOVEDI.plannedOn() + "\"")
                .containsPattern("<input type=\"hidden\" name=\"time\" value=\"18:30\"")
                .containsPattern("<input type=\"hidden\" name=\"distanceKm\" value=\"8\"");
    }

    @Test
    @DisplayName("nel foglio «Quando» i giorni della settimana a pastiglie scrivono il campo data, che è quello che parte")
    void theDayPillsWriteTheDate() {
        String when = sheet(page(), "quando", GIOVEDI);
        String field = "day-" + GIOVEDI.id();

        assertThat(when).containsPattern("<input type=\"date\" id=\"" + field + "\" name=\"day\"[^>]*value=\""
                + GIOVEDI.plannedOn() + "\"");
        List<String> pills = Pattern.compile("<input type=\"radio\"[^>]*data-day-field=\"" + field + "\"[^>]*>")
                .matcher(when).results().map(MatchResult::group).toList();
        assertThat(pills).as("da oggi a domenica: i giorni passati non si offrono").hasSize(5);
        assertThat(pills).allMatch(pill -> pill.contains("form=\"picks-" + GIOVEDI.id() + "\""));
        assertThat(pills.stream().filter(pill -> pill.contains("checked")).toList())
                .as("acceso il giorno della seduta").singleElement().asString()
                .contains("value=\"" + GIOVEDI.plannedOn() + "\"");
        assertThat(when).as("e oggi si chiama oggi").contains("<i>oggi</i>");
    }

    @Test
    @DisplayName("una seduta fatta non si sposta e non si modifica: le caselle si leggono, e dice cosa è stato registrato")
    void aDoneSessionIsReadNotEdited() {
        String page = page();
        String panel = panel(page, OGGI_FATTA);

        assertThat(cells(panel)).contains("Giorno=mer 07/10", "Disciplina=Corsa");
        assertThat(panel).as("S-168: nessuna casella apre un foglio")
                .doesNotContain("data-sheet-open").doesNotContain("foglio=");
        assertThat(page).as("e i suoi fogli non ci sono")
                .doesNotContain("id=\"quando-" + OGGI_FATTA.id() + "\"")
                .doesNotContain("id=\"allenamento-" + OGGI_FATTA.id() + "\"");
        assertThat(panel).contains("Fatta").contains("7,2 km").contains("52 min").contains("90%");
    }

    @Test
    @DisplayName("salta ed elimina in fila, sotto le caselle; una seduta saltata offre «Rimettila»")
    void theCommandsAreSkipAndDelete() {
        String page = page();
        String row = AgendaPages.element(panel(page, GIOVEDI), "class=\"agenda-panel-controls\"");
        assertThat(row).contains("/skip").contains(">Salta<").contains("/delete").contains(">Elimina<")
                .doesNotContain(">Sposta<");
        assertThat(row).as("Elimina nel colore del pericolo").containsPattern("class=\"btn btn-danger\"[^>]*>Elimina<");

        String skipped = AgendaPages.element(panel(page, VENERDI_SALTATA), "class=\"agenda-panel-controls\"");
        assertThat(skipped).contains(">Rimettila<").doesNotContain(">Salta<").contains(">Elimina<");
    }
}
