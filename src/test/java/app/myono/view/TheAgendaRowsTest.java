package app.myono.view;

import static app.myono.view.AgendaPages.LUNEDI;
import static app.myono.view.AgendaPages.OGGI;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.service.PlannedSessionService.AgendaDay;
import app.myono.service.PlannedSessionService.RecordedActivity;

/**
 * <b>Gli elenchi dell'agenda sono righe come quelle della home</b> (mock 03, taglio 3, 26/09).
 *
 * <p>Una riga di elenco si fa sempre allo stesso modo ({@code src/main/resources/CLAUDE.md}): a
 * sinistra il segno da 40 punti, il nome, sotto la riga piccola, a destra il numero o lo stato, la X
 * fuori dal collegamento. Qui ce ne sono quattro famiglie, e ognuna tiene una richiesta scritta:
 * <ul>
 *   <li>gli allenamenti registrati con la X — <i>«se in homepage inserisco un'attività manualmente,
 *       nella schermata del calendario non risulta e non posso eliminarla»</i> (il mock la toglieva,
 *       vince la richiesta);</li>
 *   <li>le sedute fuori da questa settimana, con giorno e mese nella casella;</li>
 *   <li>«Come organizzi la settimana», che dice da dove viene la regola — <i>«dal tuo storico» non è
 *       «l'hai scelto tu»</i> — e si apre anche senza script;</li>
 *   <li>i piani che si sommano, da due in su, e «Programma una seduta», che apre il foglio «Nuova seduta» (al
 *       posto di «Chiedi una settimana a Myono», andata il 09/10 con L7).</li>
 * </ul>
 */
class TheAgendaRowsTest {

    private static final RecordedActivity MANO = new RecordedActivity(UUID.randomUUID(), "running",
            8200, 44, true);
    private static final RecordedActivity ALTRO = new RecordedActivity(UUID.randomUUID(), "training",
            null, 30, false);

    private static List<AgendaDay> settimanaConRegistrati() {
        return IntStream.range(0, 7).mapToObj(LUNEDI::plusDays)
                .map(day -> new AgendaDay(day, List.of(), List.of(), List.of(),
                        day.equals(OGGI) ? List.of(MANO, ALTRO) : List.of()))
                .toList();
    }

    @Test
    @DisplayName("un allenamento registrato è una riga: la sagoma, il giorno, i numeri, e la X per toglierlo")
    void aRecordedWorkoutIsARowWithItsCross() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", settimanaConRegistrati());
            model.put("agendaHasRecorded", true);
        });

        String row = AgendaPages.element(page, "href=\"/activities/" + MANO.id() + "\"");
        String tile = AgendaPages.whole(page, page.lastIndexOf("<li", page.indexOf(row)));
        assertThat(tile).contains("record-tile").contains("record-ico")
                .contains(">Corsa<").contains("8,2 km").contains("44 min").contains("scritto a mano");
        int link = tile.indexOf("class=\"record-open\"");
        int erase = tile.indexOf("class=\"record-erase\"");
        assertThat(erase).as("la X fuori dal collegamento").isGreaterThan(tile.indexOf("</a>"));
        String form = AgendaPages.element(tile, "class=\"record-erase\"");
        assertThat(form).contains("action=\"/activities/" + MANO.id() + "/delete\"")
                .contains("name=\"back\" value=\"/planned\"")
                .contains("data-confirm=\"Sei sicuro di voler eliminare questa attività")
                .contains("class=\"orb-x\"");
        assertThat(link).isPositive();

        String other = AgendaPages.whole(page,
                page.lastIndexOf("<li", page.indexOf("href=\"/activities/" + ALTRO.id() + "\"")));
        assertThat(other).as("una disciplina senza sagoma sua ha la sagoma di una seduta, non il vuoto")
                .contains("ico-training");
    }

    /**
     * <b>«Le prossime settimane»</b> (11/12, Luca, dal mock dopo il piano di Bevel: «l'elenco delle attività nel piano [...]
     * fa schifo, soprattutto graficamente»): una tessera per settimana, la testata con quando, quante sedute, le date e i
     * totali, e sotto una riga per giorno. Una seduta rimasta indietro dice lo stato; un giorno senza sedute di una
     * settimana che viene è «Riposo». La X della riga se n'è andata: «Elimina» sta nel foglio che la riga apre.
     */
    @Test
    @DisplayName("le prossime settimane: una tessera per settimana, la riga per giorno, lo stato, il riposo e la X nel foglio")
    void theSessionsOutsideTheWeekAreWeeks() {
        PlannedSessionView avanti = AgendaPages.corsa(LocalDate.of(2026, 10, 20));
        PlannedSessionView mancata = AgendaPages.seduta(LocalDate.of(2026, 9, 29), SportType.STRENGTH,
                null, (short) 60, null, PlannedStatus.PLANNED);
        String page = AgendaPages.planned(model -> AgendaPages.fuori(model, mancata, avanti));

        assertThat(page).contains("Le prossime settimane").doesNotContain("Fuori da questa settimana");
        String week = AgendaPages.whole(page, page.lastIndexOf("<details",
                page.indexOf("data-sheet-open=\"seduta-" + avanti.id() + "\"")));
        assertThat(week).as("la settimana che viene arriva aperta, con quando, quante e le date")
                .startsWith("<details class=\"coming-week\" open=\"open\"")
                .contains(">Fra 2 settimane<").contains(">1 seduta<").contains(">19 – 25 ottobre<")
                .as("e i giorni senza sedute sono riposo")
                .contains(">Riposo<");
        String row = AgendaPages.whole(week, week.lastIndexOf("<li",
                week.indexOf("data-sheet-open=\"seduta-" + avanti.id() + "\"")));
        assertThat(row).contains(">martedì 20<").contains("8 km")
                .as("la riga si apre toccandola: il foglio della seduta, dal basso, dentro la sua riga")
                .contains("id=\"seduta-" + avanti.id() + "\"")
                .as("la X non sta più sulla riga: «Elimina» è nel foglio, con la domanda")
                .doesNotContain("record-erase");
        assertThat(AgendaPages.element(row, "<dialog")).contains("action=\"/planned/" + avanti.id() + "/delete\"")
                .contains("data-confirm=\"Sei sicuro di voler eliminare questa seduta in programma?");

        String gone = AgendaPages.whole(page, page.lastIndexOf("<details",
                page.indexOf("data-sheet-open=\"seduta-" + mancata.id() + "\"")));
        assertThat(gone).as("la settimana passata è piegata, e non inventa giorni di riposo")
                .startsWith("<details class=\"coming-week\">").contains(">Settimana scorsa<")
                .doesNotContain(">Riposo<");
        assertThat(AgendaPages.element(gone, "class=\"coming-day-when\""))
                .as("la seduta rimasta indietro lo dice, nella riga piccola")
                .containsPattern("coming-day-state\"[^>]*>Non registrata<");

        assertThat(AgendaPages.planned(model -> { }))
                .as("senza niente fuori settimana la carta non si disegna")
                .doesNotContain("Le prossime settimane");
    }

    /**
     * <b>Un tocco sulla riga apre il suo foglio dal basso</b> (Davide, via Luca, 28/09: <i>«quando clicchi
     * l'elemento si deve aprire il foglio dal basso»</i>). La riga e' un collegamento, il foglio un {@code <dialog>}
     * come quello delle altre righe. Senza script il collegamento porta a {@code ?seduta=ID}, con la settimana, il
     * mese e la pagina scritti - senza, la pagina salta alla settimana della seduta - e il server manda il foglio aperto.
     */
    @Test
    @DisplayName("la riga fuori settimana apre un foglio dal basso: un collegamento, il suo dialog, e nessun radio")
    void aRowOpensItsSheetFromTheBottom() {
        PlannedSessionView avanti = AgendaPages.corsa(LocalDate.of(2026, 10, 20));
        String page = AgendaPages.planned(model -> AgendaPages.fuori(model, avanti));
        String row = AgendaPages.whole(page, page.lastIndexOf("<li",
                page.indexOf("data-sheet-open=\"seduta-" + avanti.id() + "\"")));

        assertThat(AgendaPages.element(row, "class=\"coming-day-open\""))
                .as("un collegamento e non un'etichetta: senza script porta al foglio aperto")
                .startsWith("<a ")
                .contains("href=\"/planned?seduta=" + avanti.id() + "&amp;settimana=0&amp;mese=0&amp;pagina=0#seduta-" + avanti.id() + "\"");
        assertThat(row).as("nessun radio: la riga non apre un pannello nel gruppo della settimana")
                .doesNotContain("agenda-manage-toggle").doesNotContain("for=\"manage-");
        String sheet = AgendaPages.element(row, "<dialog");
        assertThat(sheet).contains("class=\"checkin-dialog agenda-dialog\"").contains("id=\"seduta-" + avanti.id() + "\"")
                .as("chiuso: non e' aperto a meno che il server lo chieda")
                .doesNotContain("data-sheet-autoopen")
                .as("i comandi della seduta: salta ed elimina; e non «Sposta»")
                .contains("/skip").contains("/delete").doesNotContain("/move")
                .as("e dal 06/10 le caselle del pannello, al posto della piega «Modifica»")
                .doesNotContainPattern("class=\"[^\"]*\\bplanned-edit\\b")
                .contains("data-sheet-open=\"quando-" + avanti.id() + "\"")
                .contains("data-sheet-open=\"allenamento-" + avanti.id() + "\"")
                .contains("data-sheet-open=\"nota-" + avanti.id() + "\"")
                .as("che senza script portano al foglio con la settimana, il mese e la pagina scritti")
                .contains("href=\"/planned?settimana=0&amp;mese=0&amp;pagina=0&amp;seduta=" + avanti.id()
                        + "&amp;foglio=quando\"");
        String when = AgendaPages.element(row, "id=\"quando-" + avanti.id() + "\"");
        assertThat(when).as("i fogli delle caselle stanno nella riga, dopo il suo foglio").isNotEmpty()
                .as("«Quando» di una seduta lontana non ha le pastiglie di questa settimana: i suoi giorni sono altri")
                .doesNotContain("data-day-field").doesNotContain("Un altro giorno")
                .containsPattern(">Giorno</label>\\s*<input type=\"date\"");
    }

    @Test
    @DisplayName("una seduta fuori settimana chiesta arriva con il suo foglio aperto, e dice quale parametro togliere")
    void theRequestedRowArrivesOpen() {
        PlannedSessionView avanti = AgendaPages.corsa(LocalDate.of(2026, 10, 20));
        PlannedSessionView altra = AgendaPages.corsa(LocalDate.of(2026, 10, 28));
        String page = AgendaPages.planned(model -> {
            model.put("openSession", altra.id());
            model.put("sessionError", "planned.error.distance");
            AgendaPages.fuori(model, avanti, altra);
        });
        String open = AgendaPages.element(page, "<dialog class=\"checkin-dialog agenda-dialog\" id=\"seduta-" + altra.id() + "\"");
        assertThat(open.substring(0, open.indexOf('>')))
                .containsPattern("\\sopen=\"open\"").contains("data-sheet-autoopen=\"1\"")
                .contains("data-sheet-autoopen-drop=\"seduta\"");
        assertThat(open).as("la frase del rifiuto sta dentro al foglio, dove si legge").contains("data-arrive-here");
        String week = AgendaPages.whole(page, page.lastIndexOf("<details", page.indexOf("id=\"seduta-" + altra.id() + "\"")));
        assertThat(week).as("e la sua settimana arriva aperta, anche se non è la prima")
                .startsWith("<details class=\"coming-week\" open=\"open\"");

        String shut = AgendaPages.element(page, "<dialog class=\"checkin-dialog agenda-dialog\" id=\"seduta-" + avanti.id() + "\"");
        assertThat(shut.substring(0, shut.indexOf('>'))).doesNotContain("open=").doesNotContain("data-sheet-autoopen");
        assertThat(shut).doesNotContain("data-arrive-here");
    }

    /**
     * Il foglio di una casella di una seduta fuori settimana sta sopra al foglio della riga. Senza script sono due
     * pannelli aperti, uno sotto l'altro; con lo script se ne apre uno solo all'arrivo (app.js apre il primo segnato),
     * e deve essere quello della casella, con la frase dentro: il foglio della riga resta aperto senza segno.
     */
    @Test
    @DisplayName("chiesto il foglio di una casella fuori settimana, si apre lui con la frase, non quello della riga")
    void theSheetOfACellOpensOverTheRow() {
        PlannedSessionView avanti = AgendaPages.corsa(LocalDate.of(2026, 10, 20));
        String page = AgendaPages.planned(model -> {
            model.put("openSession", avanti.id());
            model.put("openSheet", "allenamento-" + avanti.id());
            model.put("sessionError", "planned.error.distance");
            AgendaPages.fuori(model, avanti);
        });
        String row = AgendaPages.element(page, "<dialog class=\"checkin-dialog agenda-dialog\" id=\"seduta-" + avanti.id() + "\"");
        assertThat(row.substring(0, row.indexOf('>'))).containsPattern("\\sopen=\"open\"")
                .doesNotContain("data-sheet-autoopen");
        assertThat(row).doesNotContain("data-arrive-here");
        String cell = AgendaPages.element(page, "id=\"allenamento-" + avanti.id() + "\"");
        assertThat(cell.substring(0, cell.indexOf('>'))).contains("data-sheet-autoopen=\"1\"")
                .contains("data-sheet-autoopen-drop=\"foglio\"");
        assertThat(cell).contains("data-arrive-here").contains("I chilometri devono stare fra 0,1 e 500.");
    }

    @Test
    @DisplayName("i chilometri degli allenamenti registrati sono staccati dalla X: otto punti di margine sul numero")
    void theKilometresAreApartFromTheCross() throws Exception {
        Cascade css = Cascade.app();
        java.util.List<Cascade.El> number = Cascade.chain("html", "body", "main.app-shell", "section.card.agenda-week-card",
                "ul.record-list.agenda-list", "li.record-tile.agenda-row", "a.record-open", "span.record-time");
        for (Cascade.Context where : java.util.List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(Cascade.px(css.winner(number, "margin-right", where))).isGreaterThanOrEqualTo(8);
        }
    }

    @Test
    @DisplayName("i piani si sommano: la riga c'è da due in su, e porta all'elenco dei piani")
    void thePlansRowFromTwoUp() {
        assertThat(AgendaPages.planned(model -> model.put("plansInAgenda", 1L)))
                .doesNotContain("href=\"/piani\"");
        String page = AgendaPages.planned(model -> model.put("plansInAgenda", 2L));
        // Dal 26/10 un collegamento sotto i comandi della settimana (mock A), non piu' una riga.
        String link = AgendaPages.element(page, "class=\"agenda-plans\"");
        assertThat(link).contains("href=\"/piani\"").contains("Gestisci i piani · 2 piani si sommano");
    }

    @Test
    @DisplayName("la settimana vuota dice cosa fare: il + di ogni giorno e «Programma una seduta», con «Riorganizza»")
    void anEmptyWeekSaysWhatToDo() {
        // Dal 26/10 (mock A) la frase «Non hai ancora niente in programma» non c'e' piu': la settimana vuota ha un + su ogni
        // giorno e, sotto, il comando pieno, sempre.
        String empty = AgendaPages.planned(model -> { });
        String commands = AgendaPages.element(empty, "class=\"agenda-commands\"");
        assertThat(commands).contains("href=\"/planned?nuova=&amp;settimana=0&amp;mese=0#new-session\"")
                .contains("Programma una seduta").contains("href=\"/planned?ripianifica=&amp;settimana=0\"");
        assertThat(empty).doesNotContain("Non hai ancora niente in programma");
    }

    @Test
    @DisplayName("gli elenchi dell'agenda non hanno una disciplina da un altro mondo: il nome della scheda vince")
    void aGymSessionIsNamedByItsSchedule() {
        PlannedSessionView palestra = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
                LocalDate.of(2026, 10, 21), null, null, (short) 50, UUID.randomUUID(), "Forza B",
                null, PlannedStatus.PLANNED, null, null);
        String page = AgendaPages.planned(model -> AgendaPages.fuori(model, palestra));
        String row = AgendaPages.whole(page, page.lastIndexOf("<li",
                page.indexOf("data-sheet-open=\"seduta-" + palestra.id() + "\"")));

        assertThat(row).containsPattern("coming-day-name\">Forza B<").contains("50m");
    }
}
