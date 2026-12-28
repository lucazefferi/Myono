package app.myono.view;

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

import app.myono.dto.AdaptedWeek;
import app.myono.dto.WeekRequest;
import app.myono.model.SportType;
import app.myono.service.AdaptedWeekService;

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

    /**
     * La settimana che cambia, sopra ai giorni (07/11, Luca: <i>«deve farmi vedere la settimana [...] dove ho gli allenamenti
     * programmati e quali [...] I giorni in cui non ci sono icone, ci metti l'iniziale del giorno»</i>); e il foglio a schermo
     * intero (<i>«deve aprirsi tutta e coprire tutto lo schermo»</i>), chiesto alla cascata.
     */
    @Test
    @DisplayName("sopra ai giorni la settimana: le sagome delle sedute, l'iniziale dove non c'è niente; il foglio a schermo intero")
    void theWeekIsAboveTheDays() {
        List<app.myono.service.PlannedSessionService.MonthCell> week = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate day = MONDAY.plusDays(col);
            week.add(new app.myono.service.PlannedSessionService.MonthCell(day, true, false, false,
                    col == 0 ? List.of("strength") : col == 1 ? List.of("running") : List.of()));
        }
        String sheet = sheet(Map.of("replanWeek", week));
        String strip = sheet.substring(sheet.indexOf("<ol class=\"replan-week-strip\""), sheet.indexOf("</ol>",
                sheet.indexOf("<ol class=\"replan-week-strip\"")));
        assertThat(strip).containsPattern("data-sport=\"strength\"").containsPattern("data-sport=\"running\"")
                .as("mercoledì vuoto: la sua iniziale").containsPattern("class=\"replan-week-l\"[^>]*>M<")
                .as("niente collegamenti: si guarda").doesNotContain("<a ").doesNotContain("<button");
        assertThat(sheet.indexOf("replan-week-strip")).as("sopra ai giorni e alle parole")
                .isPositive().isLessThan(sheet.indexOf("name=\"testo\""));
        // 29/11, Luca: «I tuoi giorni toglilo. Diventa "le tue attività programmate". E mettilo sopra».
        assertThat(sheet).contains(">Le tue attività programmate</p>");
        assertThat(sheet.indexOf("Le tue attività programmate")).isLessThan(sheet.indexOf("replan-week-strip"));
    }

    @Test
    @DisplayName("aperto, senza anteprima: la settimana nell'occhiello, la casella con il suo tetto, e in fondo «Vedi proposta»")
    void theEmptySheet() {
        String sheet = sheet(Map.of());

        assertThat(sheet).contains("open=\"open\"").contains("data-sheet-autoopen-drop=\"ripianifica\"")
                .contains("Questa settimana · 26 ott – 1 nov").contains(">Riorganizza la settimana<")
                .as("il nome di Luca del 30/10, sul comando e sul foglio").doesNotContain("Ripianifica")
                .contains("action=\"/planned/ripianifica\"").contains("name=\"testo\"")
                .contains("maxlength=\"" + app.myono.dto.TextLimits.WEEK_REQUEST + "\"")
                .doesNotContain("Conferma").doesNotContain("??")
                // Luca, 06/12: «Non ha senso che ci sia il bottone "vedi proposta" nel coso e sotto già "riorganizza"».
                .doesNotContain(">Riorganizza<").doesNotContain("replan-foot")
                // e una frase sola, sintetica (06/12: «ingloba i due, spiega come riorganizzare o se va bene cliccare lascia così»)
                // 11/12, Luca: «Il bottone messo dentro la input mi dà l'impressione che devo per forza compilare il testo».
                .contains(">Puoi anche lasciare vuoto.<")
                // A passi (Luca, 06/12: «facciamo a blocchi anche questa sezione»): senza proposta è il passo 1, senza freccia.
                .contains(">Passo 1 di 2<").doesNotContain("data-replan-step=\"2\"").doesNotContain("data-replan-back")
                .doesNotContain("is-away");
        // Luca, 11/12: «Farei in modo che vedi proposta diventi il bottone principale», «il bottone "lascia così" non serve a
        // molto basta andare indietro», e i giorni «sotto il box di testo»: la casella senza bottone, i giorni, poi il bottone.
        assertThat(sheet).doesNotContain("ripianifica-lascia").doesNotContain("Lascia così").doesNotContain("replan-send")
                .containsPattern("(?s)class=\"btn btn-primary checkin-submit replan-see\" type=\"submit\" form=\"ripianifica-testo\""
                        + "[^>]*>\\s*<span class=\"ai-mark\" aria-hidden=\"true\">\\s*<span class=\"ico ico-ai\".*?</span>\\s*</span>\\s*"
                        + "<span data-sheet-save-label>Vedi proposta</span>")
                .containsOnlyOnce("checkin-submit");
        int box = sheet.indexOf("<form id=\"ripianifica-testo\"");
        assertThat(sheet.indexOf("class=\"replan-act\"")).as("in fondo, dopo la casella e dopo i giorni")
                .isGreaterThan(sheet.indexOf("</form>", box)).isGreaterThan(sheet.lastIndexOf("ripianifica-giorni"));
    }

    /**
     * A test is drawn as its session, in yellow, and a race keeps its star (11/12, a tester: «nel giorno venerdì non mette il
     * test»; Luca: «Il test VALE come una seduta! Devono essere trattati allo stesso modo»).
     */
    @Test
    @DisplayName("nella settimana del foglio il test è la sua seduta con la T, la gara la sua disciplina con la bandiera")
    void theTestIsDrawnAsItsSession() {
        List<app.myono.service.PlannedSessionService.MonthCell> week = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate day = MONDAY.plusDays(col);
            List<app.myono.dto.AthleteEventView> marked = col == 4 ? List.of(new app.myono.dto.AthleteEventView(
                    java.util.UUID.randomUUID(), day, app.myono.model.EventKind.TEST, "Test di forza", null,
                    app.myono.model.SportType.STRENGTH, 4, null, null, null, false))
                    : col == 6 ? List.of(new app.myono.dto.AthleteEventView(java.util.UUID.randomUUID(), day,
                    app.myono.model.EventKind.RACE, "10 km di Genova", null, app.myono.model.SportType.RUNNING, 6, null, null,
                    null, false)) : List.of();
            week.add(new app.myono.service.PlannedSessionService.MonthCell(day, true, false, false,
                    col == 4 ? List.of("strength") : List.of(), marked));
        }
        String sheet = sheet(Map.of("replanWeek", week));
        String strip = sheet.substring(sheet.indexOf("<ol class=\"replan-week-strip\""), sheet.indexOf("</ol>",
                sheet.indexOf("<ol class=\"replan-week-strip\"")));
        // 11/12, Luca: «non va bene mai che sia solo la stellina in un angolino della casella [...] l'icona della disciplina
        // prende in più la T, la stellina o la bandiera».
        assertThat(strip).containsPattern("(?s)class=\"sport-ink agenda-month-sport is-test is-tinted tint-test[^\"]*\" data-sport=\"strength\">.*?"
                        + "<span class=\"agenda-month-sign is-test\" aria-hidden=\"true\">T</span>")
                .containsPattern("(?s)class=\"sport-ink agenda-month-sport is-race is-tinted tint-race[^\"]*\" data-sport=\"running\">.*?"
                        + "<span class=\"agenda-month-sign is-race\" aria-hidden=\"true\">\\s*<svg")
                .as("niente stellina d'angolo").doesNotContain("replan-week-star")
                .contains("- 10 km di Genova\"").doesNotContain("- Test di forza");
    }

    @Test
    @DisplayName("con l'anteprima: le due file con la freccia, le parole rimaste, l'elenco nei campi nascosti, «Conferma la riorganizzazione»")
    void thePreview() {
        UUID easy = UUID.randomUUID();
        WeekRequest request = new WeekRequest(Set.of(MONDAY.plusDays(5)),
                Map.of(LONG_RUN, MONDAY.plusDays(6), easy, MONDAY.plusDays(4)), Map.of(MONDAY.plusDays(4), 45));
        String sheet = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));

        assertThat(sheet).contains(">Sabato sono via</textarea>").contains("class=\"card adapt-card replan-preview\"")
                .contains("data-adapt").containsPattern("<path class=\"adapt-arc is-c0\"")
                .contains("Sabato non puoi, me l&#39;hai detto.").contains("1 spostata")
                .contains("action=\"/planned/ripianifica/applica\"")
                .contains("name=\"visto\" value=\"abc123\"")
                .contains("name=\"cannot\" value=\"2026-10-31\"")
                .contains("name=\"sposta\" value=\"" + LONG_RUN + ":2026-11-01\"")
                .contains("name=\"sposta\" value=\"" + easy + ":2026-10-30\"").doesNotContain("name=\"il\"")
                .contains("name=\"minuti\" value=\"2026-10-30:45\"")
                .contains(">Conferma la riorganizzazione<").doesNotContain("Rileggi");
        // Luca, 04/11, con «Riorganizza» e «Applica» uno sopra l'altro: «Dopo che ho fatto riorganizza [...] a quel punto
        // diventa applica». Un bottone colorato solo: «Riorganizza» c'è, nascosto, e torna se si scrive ancora (app.js).
        String words = sheet.substring(sheet.indexOf("<form id=\"ripianifica-testo\""),
                sheet.indexOf("</form>", sheet.indexOf("<form id=\"ripianifica-testo\"")));
        assertThat(words).as("niente più «Riorganizza» sotto la casella").doesNotContain(">Riorganizza<");
        // Luca, 06/12: «nel momento in cui utente clicca vedi proposta [Lascia così] sparisce e viene sostituito poi da
        // "conferma" col logo delle frecce che girano».
        // E dal 06/12 dentro l'anteprima, sopra «Il piano» (Luca, con la cattura: «il bottone conferma la riorganizzazione,
        // chiamalo così, deve stare lì perché rimane alto e sembra fuori»): sotto la casella non resta niente.
        // Dall'11/12 «Vedi proposta» è il bottone in fondo al passo 1, che con la proposta è lontano: la freccia lo riporta.
        String stepOne = sheet.substring(sheet.indexOf("<div class=\"replan-step"), sheet.indexOf("data-replan-step=\"2\""));
        assertThat(stepOne).as("il passo 1, lontano, con il suo bottone").contains("is-away").contains("class=\"replan-act\"");
        assertThat(sheet).doesNotContain(">Lascia così<").containsOnlyOnce("data-replan-apply");
        // Dall'11/12 in fondo al passo 2, come nel passo 1 (Luca: «togliere il bottone sotto nuova proposta [...] mettendo due
        // bottoni [...] con un ordine gerarchico simile a quello del primo step»): il pieno, poi «Nuova proposta» secondario.
        String foot = sheet.substring(sheet.indexOf("class=\"replan-act replan-act-two\""));
        assertThat(sheet.indexOf("replan-act replan-act-two")).as("dopo la seconda casella")
                .isGreaterThan(sheet.indexOf("id=\"ripianifica-ancora-parole\""));
        assertThat(foot).containsPattern("(?s)class=\"replan-confirm\">\\s*<button class=\"btn btn-primary checkin-submit\"[^>]*"
                + "form=\"ripianifica-applica\"[^>]*data-replan-apply[^>]*>\\s*<svg.*?"
                + "<span data-sheet-save-label>Conferma la riorganizzazione</span>.*?"
                + "<button class=\"btn btn-secondary replan-again-send\" type=\"submit\" form=\"ripianifica-ancora\"[^>]*>"
                // Dal 12/12 con le tre stelline davanti: «Nuova proposta» chiama il modello.
                + "<span class=\"ai-mark\" aria-hidden=\"true\">\\s*<span class=\"ico ico-ai\".*?</span>\\s*</span><span"
                + "\\s*data-sheet-save-label>Nuova proposta</span>");
        String again = sheet.substring(sheet.indexOf("<form id=\"ripianifica-ancora\""),
                sheet.indexOf("</form>", sheet.indexOf("<form id=\"ripianifica-ancora\"")));
        assertThat(again).as("niente bottone dentro la casella").doesNotContain("type=\"submit\"");
        assertThat(sheet).as("«riposo» solo sul giorno in cui non può").containsOnlyOnce(">riposo<");
    }

    /**
     * Luca, 06/12: <i>«facciamo a blocchi anche questa sezione. Quando uno clicca vedi proposta, passa allo step 2, al blocco 2,
     * che è le linee della riorganizzazione, con scritto col box, il bottone conferma la riorganizzazione e sotto un secondo box
     * di testo per scrivere nel caso il primo non andasse bene»</i>.
     */
    @Test
    @DisplayName("a passi: con la proposta il passo 2 - la proposta, «Conferma», poi una seconda casella; il passo 1 resta, lontano")
    void theProposalIsStepTwo() {
        String sheet = sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true),
                "replanError", "replan.error.changed"));

        assertThat(sheet).contains(">Passo 2 di 2<").contains("data-replan-back")
                .contains("class=\"replan-step is-away\" data-replan-step=\"1\"");
        int one = sheet.indexOf("data-replan-step=\"1\"");
        int two = sheet.indexOf("data-replan-step=\"2\"");
        assertThat(two).isGreaterThan(one);
        String stepOne = sheet.substring(one, two);
        String stepTwo = sheet.substring(two);
        assertThat(stepOne).contains("id=\"ripianifica-testo\"").contains("class=\"replan-weeks\"")
                .doesNotContain("replan-preview");
        assertThat(stepTwo).contains("class=\"card adapt-card replan-preview\"").contains("data-replan-apply");
        int again = stepTwo.indexOf("<form id=\"ripianifica-ancora\"");
        assertThat(again).as("la seconda casella sotto la proposta").isGreaterThan(stepTwo.indexOf(">Il piano<"));
        assertThat(stepTwo.substring(again)).contains("action=\"/planned/ripianifica\"")
                .contains("name=\"prima\" value=\"Sabato sono via\"")
                .containsPattern("<textarea id=\"ripianifica-ancora-parole\" name=\"testo\"")
                .contains(">Non ti convince? Scrivi cosa cambiare<").contains(">Nuova proposta<");
        assertThat(sheet.indexOf("class=\"alert alert-error\"")).as("un errore si vede in tutti e due i passi").isPositive()
                .isLessThan(one);
    }

    /**
     * Luca, 29/11: <i>«voglio che d'ora in poi il modello scriva la motivazione della proposta in un piccolo box, facciamo
     * capire che è intelligente»</i>. Il perché sta sotto l'occhiello; le sedute tolte e i giorni leggeri tornano ad «Applica»
     * nei campi nascosti, come il resto dell'elenco.
     */
    @Test
    @DisplayName("il perché in un riquadro, e le sedute tolte, i giorni leggeri e il perché nei campi nascosti per «Applica»")
    void theWhyIsSaid() {
        WeekRequest request = new WeekRequest(Set.of(), Map.of(), Map.of()).dropping(Set.of(LONG_RUN),
                Set.of(MONDAY.plusDays(5)), "Domani doni il sangue: oggi riposo, e sabato solo cose leggere.");
        String sheet = sheet(Map.of("replanText", "Domani dono il sangue", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));

        String why = sheet.substring(sheet.indexOf("class=\"replan-why\""), sheet.indexOf("</div>",
                sheet.indexOf("class=\"replan-why\"")));
        assertThat(why).contains(">Perché<").contains("Domani doni il sangue: oggi riposo, e sabato solo cose leggere.");
        // Il bottone in fondo, dopo il perché e il piano (11/12).
        assertThat(sheet.indexOf("data-replan-apply")).isGreaterThan(sheet.indexOf(">Il piano<"));
        assertThat(sheet).contains("name=\"togli\" value=\"" + LONG_RUN + "\"")
                .contains("name=\"leggero\" value=\"2026-10-31\"")
                .contains("name=\"perche\" value=\"Domani doni il sangue: oggi riposo, e sabato solo cose leggere.\"");

        String silent = sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));
        assertThat(silent).as("senza un perché, niente riquadro").doesNotContain("class=\"replan-why\"")
                .doesNotContain("name=\"perche\"");
        String impossible = sheet(Map.of("replanText", "Domani dono il sangue", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), false)));
        assertThat(impossible).as("sopra «nessuna settimana tiene» il perché direbbe il falso")
                .doesNotContain("class=\"replan-why\"");
    }

    /**
     * Luca, 06/12, con la cattura: <i>«lunedì, mercoledì e venerdì corsa»</i> con una corsa sola in settimana. La proposta non
     * aggiunge sedute, e lo dice, un giorno per riga; e i giorni che mancano tornano all'anteprima nei campi nascosti.
     */
    @Test
    @DisplayName("una disciplina voluta senza una seduta da metterci si dice, giorno per giorno, anche quando niente cambia")
    void aMissingSessionIsSaid() {
        WeekRequest request = new WeekRequest(Set.of(), Map.of(), Map.of()).lacking(List.of(
                new WeekRequest.Missing(MONDAY, SportType.RUNNING), new WeekRequest.Missing(MONDAY.plusDays(2), SportType.RUNNING)));
        String sheet = sheet(Map.of("replanText", "lunedì, mercoledì e venerdì corsa", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));

        assertThat(sheet).contains("<li>Lunedì: in questa settimana non c&#39;è una seduta di corsa da metterci, e la proposta"
                + " non ne aggiunge.</li>")
                .contains("<li>Mercoledì: in questa settimana non c&#39;è una seduta di corsa da metterci")
                .contains("name=\"manca\" value=\"2026-10-26:RUNNING\"")
                .contains("name=\"manca\" value=\"2026-10-28:RUNNING\"");
        assertThat(sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true))))
                .doesNotContain("replan-missing").doesNotContain("name=\"manca\"");
    }

    /**
     * <b>Il test segnato si sposta anche lui</b> (Luca, 04/11: «Metti palestra venerdì, test corsa sabato e easy run domenica»,
     * e in Home il test dei 5 km restava mercoledì). Nel piano resta dov'era, nella settimana arriva dove va, con il suo segno
     * nell'angolo e il suo perché; e torna ad «Applica» in un campo nascosto suo.
     */
    @Test
    @DisplayName("un test spostato: il segno nel piano e nella settimana, il perché, e il campo nascosto per «Applica»")
    void aTestMoves() {
        UUID test = UUID.randomUUID();
        List<AdaptedWeek.Day> plan = new ArrayList<>();
        List<AdaptedWeek.Day> adapted = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            plan.add(new AdaptedWeek.Day(col, MONDAY.plusDays(col), List.of(), col == 2 ? "c0" : null, col == 2 ? "0" : "",
                    false, false, col == 2));
            adapted.add(new AdaptedWeek.Day(col, MONDAY.plusDays(col), List.of(), col == 5 ? "c0" : null,
                    col == 2 || col == 5 ? "0" : "", false, false, col == 5));
        }
        AdaptedWeek week = new AdaptedWeek(MONDAY, plan, adapted, List.of(new AdaptedWeek.Change(0, AdaptedWeek.Op.MOVE, 2, 5,
                "c0", "Test dei 5 km", "Il test da mercoledì a sabato, come hai chiesto.")), "abc-1");
        WeekRequest request = new WeekRequest(Set.of(), Map.of(), Map.of()).movingTests(Map.of(test, MONDAY.plusDays(5)));
        String sheet = sheet(Map.of("replanText", "test corsa sabato", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(week, true)));

        assertThat(sheet).contains("Il test da mercoledì a sabato, come hai chiesto.").contains("1 spostata")
                .containsPattern("<path class=\"adapt-arc is-c0\"")
                .contains("name=\"test\" value=\"" + test + ":2026-10-31\"")
                .as("nel piano il segno nell'angolo, nella settimana l'orologio al posto della sagoma").containsOnlyOnce("adapt-test-mark")
                .contains(">test<");
    }

    /**
     * <b>Il grafico sempre</b> (04/11, Luca, sulla carta di produzione con la sola «La tua settimana»: <i>«nella
     * riorganizzazione si deve SEMPRE mostrare grafico con linee che spostano sedute, è una dell'informazione proposition
     * forte utente deve vederla»</i>). Una settimana che non cambia ha anche lei il piano sopra, con le lettere dei giorni, e
     * la settimana sotto, e poi la frase; senza linee, che sono solo degli spostamenti. Sotto gli orari restava una fila sola
     * (fino al 13/11, quando la pagina se n'è andata).
     */
    @Test
    @DisplayName("una riorganizzazione che non sposta niente: le due file con le lettere, nessuna linea, poi «va già bene»")
    void nothingMovesAndTheGraphIsStillThere() {
        // Una corsa martedì e il lungo sabato, che restano dove sono.
        AdaptedWeek.Item run = new AdaptedWeek.Item(SportType.RUNNING, new BigDecimal("8"), 45, null, false, false);
        AdaptedWeek.Item longRun = new AdaptedWeek.Item(SportType.RUNNING, new BigDecimal("18"), 110, null, false, false);
        List<AdaptedWeek.Day> days = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            days.add(new AdaptedWeek.Day(col, MONDAY.plusDays(col),
                    col == 1 ? List.of(run) : col == 5 ? List.of(longRun) : List.of(), null, ""));
        }
        AdaptedWeek still = new AdaptedWeek(MONDAY, days, days, List.of(), "abc123");
        String sheet = sheet(Map.of("replanText", "", "replanRequest", new WeekRequest(Set.of(), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(still, true)));
        String card = sheet.substring(sheet.indexOf("class=\"card adapt-card replan-preview\""));

        // Le lettere dei giorni anche sopra il piano (Luca, 04/11: «Qua sopra metti sempre lmmgvsd»), prima delle caselle.
        String letters = card.substring(card.indexOf("adapt-week-letters"), card.indexOf("adapt-week adapt-week-plan"));
        assertThat(java.util.regex.Pattern.compile(">([A-Z])</span>").matcher(letters).results()
                .map(m -> m.group(1)).collect(java.util.stream.Collectors.joining())).isEqualTo("LMMGVSD");
        assertThat(card).contains("adapt-week adapt-week-plan").contains("adapt-mini").contains(">Il piano<")
                .as("niente si sposta: nessuna linea (Luca, 04/11: «quelle che rimangono ugual non mettere linee dritte»)")
                .doesNotContain("adapt-arc").doesNotContain("adapt-stay").doesNotContain(">La tua settimana<")
                .contains("va già bene");
        // E il bottone c'è, anche qui (Luca, 04/11: «non permette di salvarla»), in fondo al passo 2 (11/12).
        assertThat(sheet).containsPattern("checkin-submit\"[^>]*form=\"ripianifica-applica\"[^>]*data-replan-apply");
    }

    /**
     * <b>Una seduta che salta non ha la linea</b> (04/11, Luca: <i>«Le sedute eliminate niente linea serve esclusivamente a
     * comprendere visivamente, graficamente, quelle che sono state spostate»</i>): nel piano ha la croce, e nessun arco
     * parte da lei. Le linee sono solo degli spostamenti.
     */
    @Test
    @DisplayName("una seduta che salta: la croce nel piano, nessuna linea")
    void aDroppedSessionHasNoLine() {
        AdaptedWeek.Item longRun = new AdaptedWeek.Item(SportType.RUNNING, new BigDecimal("18"), 110, null, false, true);
        List<AdaptedWeek.Day> plan = new ArrayList<>();
        List<AdaptedWeek.Day> adapted = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate date = MONDAY.plusDays(col);
            plan.add(new AdaptedWeek.Day(col, date, col == 5 ? List.of(longRun) : List.of(), null, col == 5 ? "0" : ""));
            adapted.add(new AdaptedWeek.Day(col, date, List.of(), null, col == 5 ? "0" : "", col == 5));
        }
        AdaptedWeek dropped = new AdaptedWeek(MONDAY, plan, adapted, List.of(new AdaptedWeek.Change(0, AdaptedWeek.Op.DROP, 5,
                5, null, "Il lungo · 18 km", "Sabato non puoi, e non c'era un altro posto.")), "abc123");
        String sheet = sheet(Map.of("replanText", "", "replanRequest", new WeekRequest(Set.of(), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(dropped, true)));
        String card = sheet.substring(sheet.indexOf("class=\"card adapt-card replan-preview\""));

        assertThat(card).contains("is-dropped").contains("1 salta").doesNotContain("adapt-arc");
    }

    /**
     * <b>Una seduta tolta oggi per un dolore torna</b> (07/11, Luca: «Riorganizza stesso giorno? Sì, deve proporre di
     * rimetterla»): nel piano barrata dov'era, nella settimana dove torna, con la sua linea se cambia giorno, «1 torna» e il
     * perché.
     */
    @Test
    @DisplayName("una seduta che torna: barrata nel piano, nella settimana dove torna, la linea, «1 torna» e il perché")
    void aSessionComesBack() {
        AdaptedWeek.Item struck = new AdaptedWeek.Item(SportType.RUNNING, new BigDecimal("8"), 50, "c0", false, true);
        AdaptedWeek.Item back = new AdaptedWeek.Item(SportType.RUNNING, new BigDecimal("8"), 50, "c0", false, false);
        List<AdaptedWeek.Day> plan = new ArrayList<>();
        List<AdaptedWeek.Day> adapted = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate date = MONDAY.plusDays(col);
            plan.add(new AdaptedWeek.Day(col, date, col == 1 ? List.of(struck) : List.of(), col == 1 ? "c0" : null,
                    col == 1 ? "0" : ""));
            adapted.add(new AdaptedWeek.Day(col, date, col == 3 ? List.of(back) : List.of(), col == 3 ? "c0" : null,
                    col == 1 || col == 3 ? "0" : ""));
        }
        AdaptedWeek week = new AdaptedWeek(MONDAY, plan, adapted, List.of(new AdaptedWeek.Change(0, AdaptedWeek.Op.BACK, 1, 3,
                "c0", "Le ripetute · 8 km", "Tolta oggi per il dolore, che non la carica più: torna giovedì.")), "abc123");
        String sheet = sheet(Map.of("replanText", "", "replanRequest", new WeekRequest(Set.of(), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(week, true)));
        String card = sheet.substring(sheet.indexOf("class=\"card adapt-card replan-preview\""));

        assertThat(card).contains("is-dropped").contains("1 torna").contains("adapt-arc")
                .contains("Tolta oggi per il dolore, che non la carica più: torna giovedì.");
    }

    @Test
    @DisplayName("un compromesso che la settimana migliore non evita: detto sotto i perché, con la frase della chat")
    void theCompromiseIsSaid() {
        // M5, 01/11: «Resta un compromesso» lo diceva solo la chat; l'anteprima mostrava la settimana senza dirlo.
        AdaptedWeek moved = longRunToSunday();
        AdaptedWeek week = new AdaptedWeek(MONDAY, moved.plan(), moved.adapted(), moved.changes(), "abc123", null,
                List.of("chat.action.summary.rearrangeCompromise.hard_back_to_back"));
        String sheet = sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(week, true)));

        assertThat(sheet).contains("class=\"adapt-compromises\"")
                .contains("Resta un compromesso: due giorni duri vicini, perché non c&#39;era un altro posto.");
        assertThat(sheet.indexOf("adapt-compromises")).as("sotto i perché").isGreaterThan(sheet.indexOf("adapt-whys"));
        assertThat(sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true))))
                .as("nessun compromesso, nessun elenco").doesNotContain("adapt-compromises");

        for (app.myono.service.WeekRearranger.Compromise each : app.myono.service.WeekRearranger.Compromise.values()) {
            AdaptedWeek one = new AdaptedWeek(MONDAY, moved.plan(), moved.adapted(), moved.changes(), "abc123", null,
                    List.of(each.messageKey()));
            assertThat(sheet(Map.of("replanText", "x", "replanRequest",
                    new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                    "replanPreview", new AdaptedWeekService.Preview(one, true))))
                    .as(each + " ha la sua frase").contains("Resta un compromesso").doesNotContain("??");
        }
    }

    @Test
    @DisplayName("un giorno con meno tempo della palestra: il consiglio sotto i perché, anche quando niente cambia")
    void theAdviceIsSaid() {
        // 13/11, Luca: «le schede che hai in programma sono più lunghe, fai solo gli esercizi principali».
        AdaptedWeek moved = longRunToSunday();
        String line = "La scheda di venerdì dura più di mezz'ora: fai solo gli esercizi principali, i primi della scheda.";
        AdaptedWeek still = new AdaptedWeek(MONDAY, moved.plan(), moved.plan(), List.of(), "abc123", null, List.of(),
                List.of(line));
        String sheet = sheet(Map.of("replanText", "Venerdì ho mezz'ora", "replanRequest",
                new WeekRequest(Set.of(), Map.of(), Map.of(MONDAY.plusDays(4), 30)),
                "replanPreview", new AdaptedWeekService.Preview(still, true)));

        assertThat(sheet).contains("class=\"adapt-compromises adapt-advice\"")
                .contains("La scheda di venerdì dura più di mezz&#39;ora: fai solo gli esercizi principali");
        assertThat(sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(moved, true))))
                .as("nessun consiglio, nessun elenco").doesNotContain("adapt-advice");
    }

    @Test
    @DisplayName("due sedute nello stesso giorno ne salverebbero: la domanda, i due bottoni, e la risposta nel campo nascosto")
    void theDoublesQuestion() {
        WeekRequest request = new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of());
        String asking = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true, 2)));

        assertThat(asking).contains("Per non far saltare 2 sedute dovrei metterne due nello stesso giorno")
                .containsPattern("form=\"ripianifica-applica\"\\s+name=\"risposta\"\\s+value=\"doppie-no\"")
                .contains(">Lascia saltare<").contains(">Due nello stesso giorno<").doesNotContain("name=\"doppie\"");
        assertThat(sheet(Map.of("replanText", "x", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true, 1))))
                .contains("Per non far saltare una seduta");

        String answered = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request.doubling(true),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true, 0)));
        assertThat(answered).doesNotContain("replan-doubles").contains("name=\"doppie\" value=\"si\"");
    }

    @Test
    @DisplayName("«Quando approvo io»: due attività uguali di fila ne salverebbero, la domanda, i due bottoni, e la risposta nascosta")
    void theAlikeQuestion() {
        WeekRequest request = new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of());
        String asking = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true, 0, 1)));

        assertThat(asking).as("Luca, 05/11: «quando approvo io»")
                .contains("Per non far saltare una seduta metterei due attività uguali in giorni di fila")
                .containsPattern("form=\"ripianifica-applica\"\\s+name=\"risposta\"\\s+value=\"difila-si\"")
                .contains(">Sì, di fila<").doesNotContain("name=\"difila\"").doesNotContain("Due nello stesso giorno");

        String answered = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request.allowingAlike(true),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true, 0, 0)));
        assertThat(answered).doesNotContain("replan-alike").contains("name=\"difila\" value=\"si\"");
    }

    @Test
    @DisplayName("le parole prima dei tuoi giorni (29/11): un tocco sul giorno lo seleziona o deseleziona, e niente ore (13/11)")
    void theWordsComeFirst() {
        // Luca, 02/11: «deve sempre offrire menù settimana con giorni da selezionare»; 13/11: «togli la selezione delle ore
        // disponibili da riorganizza la settimana». Sabato è un giorno «no» del piano, martedì l'ha tolto lui.
        java.util.List<app.myono.dto.DayAvailability> days = java.util.Arrays.stream(java.time.DayOfWeek.values())
                .map(day -> new app.myono.dto.DayAvailability(day, day != java.time.DayOfWeek.SATURDAY
                        && day != java.time.DayOfWeek.TUESDAY, day == java.time.DayOfWeek.TUESDAY))
                .toList();
        app.myono.dto.AvailableWeek week = new app.myono.dto.AvailableWeek(MONDAY, days, false);
        String sheet = sheet(Map.of("replanDays", week, "replanOpenDay", "MONDAY"));

        // 30/11, Luca: «I tuoi giorni toglilo era inteso solo la scritta»: i giorni restano, la scritta no.
        assertThat(sheet).doesNotContain("I tuoi giorni").contains("id=\"ripianifica-giorni\"")
                .doesNotContain("required").doesNotContain("/orari");
        // Luca, 04/11: «Tocco, seleziona, lo ritocco, lo deseleziono». Ogni giorno è un bottone del modulo del tocco.
        assertThat(sheet).containsPattern("<form id=\"ripianifica-tocco\" action=\"/planned/ripianifica/giorno\" method=\"post\">")
                .containsPattern("<button class=\"avail-day\" type=\"submit\" form=\"ripianifica-tocco\" name=\"giorno\" value=\"TUESDAY\"")
                .containsPattern("<button class=\"avail-day\" type=\"submit\" form=\"ripianifica-tocco\" name=\"giorno\" value=\"SATURDAY\"")
                .contains("<button class=\"avail-day is-set is-on\" type=\"submit\" form=\"ripianifica-tocco\" name=\"giorno\" value=\"MONDAY\"")
                .doesNotContain("name=\"settimana\" value=\"1\"").doesNotContain("name=\"anteprima\"");
        String days7 = sheet.substring(sheet.indexOf("id=\"ripianifica-giorni\""), sheet.indexOf("</section>",
                sheet.indexOf("id=\"ripianifica-giorni\"")));
        assertThat(days7).as("niente ore: né le caselle sotto i giorni, né il pannello del giorno, né i minuti")
                .doesNotContain("avail-t").doesNotContain("id=\"ripianifica-giorno\"").doesNotContain("name=\"minuti\"")
                .doesNotContain("Quante ore").doesNotContain("data-avail-autosave").doesNotContainPattern(">\\d+h<");
        // Luca, 29/11: «sposta il box in cui scrivere sopra alle caselle da spuntare, puntiamo maggiormente alla fruizione
        // frictionless e immediata del testo». Fino ad allora i giorni venivano prima (02/11).
        assertThat(sheet.indexOf("ripianifica-parole")).as("le parole prima dei giorni")
                .isLessThan(sheet.indexOf("ripianifica-giorni"));

        String next = sheet(Map.of("replanDays", week, "replanNext", true, "replanShown", true));
        String form = next.substring(next.indexOf("<form id=\"ripianifica-tocco\""), next.indexOf("</form>",
                next.indexOf("<form id=\"ripianifica-tocco\"")));
        assertThat(form).as("la settimana dopo, e dopo «Riorganizza» il tocco tiene l'anteprima")
                .contains("name=\"settimana\" value=\"1\"").contains("name=\"anteprima\" value=\"1\"");
    }

    @Test
    @DisplayName("un lento allungato per riprendere i km: la freccia in su, la riga «1 allungata»")
    void aLongerRunShows() {
        // Era provato sotto gli orari (TheLifestylePageRendersTest, tolta il 13/11 con la pagina): lo stesso frammento.
        AdaptedWeek moved = longRunToSunday();
        List<AdaptedWeek.Day> adapted = new ArrayList<>(moved.adapted());
        adapted.set(2, new AdaptedWeek.Day(2, MONDAY.plusDays(2), List.of(new AdaptedWeek.Item(SportType.RUNNING,
                new BigDecimal("9.5"), 57, null, false, false, true)), null, "1"));
        AdaptedWeek week = new AdaptedWeek(MONDAY, moved.plan(), adapted, List.of(moved.changes().get(0),
                new AdaptedWeek.Change(1, AdaptedWeek.Op.EXTEND, 2, 2, null, "Il lento · 8 km → 9,5 km", "Riprende…")),
                "abc123");
        String sheet = sheet(Map.of("replanText", "Sabato sono via",
                "replanRequest", new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(week, true)));

        assertThat(sheet).contains("is-longer").contains("class=\"adapt-up\"").contains("1 allungata")
                .contains("Il lento · 8 km → 9,5 km");
    }

    @Test
    @DisplayName("una gara segnata domenica: la bandiera nelle due file, e sotto «gara», non «riposo»")
    void theRaceShows() {
        AdaptedWeek moved = longRunToSunday();
        List<AdaptedWeek.Day> plan = new ArrayList<>(moved.plan());
        List<AdaptedWeek.Day> adapted = new ArrayList<>(moved.adapted());
        // Il lungo va a venerdì, la domenica è della gara.
        AdaptedWeek.Day sun = plan.get(6);
        plan.set(6, new AdaptedWeek.Day(6, sun.date(), List.of(), null, "", false, true));
        AdaptedWeek.Day aSun = adapted.get(6);
        adapted.set(6, new AdaptedWeek.Day(6, aSun.date(), List.of(), null, "", false, true));
        AdaptedWeek week = new AdaptedWeek(MONDAY, plan, adapted, moved.changes(), "abc123");

        String sheet = sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(week, true)));

        assertThat(sheet).containsPattern("class=\"adapt-mini[^\"]*is-race")
                .containsPattern("class=\"adapt-day[^\"]*is-race").contains(">gara<");
    }

    @Test
    @DisplayName("«Conferma» ha trovato sedute spostate a mano: la domanda, «Lasciale così» e «Spostale», niente «Conferma»")
    void theHandMovedQuestion() {
        WeekRequest request = new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of());
        String asking = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request, "replanAskHand", true,
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));

        assertThat(asking).contains("Hai spostato manualmente delle sedute: vuoi spostarle, o preferisci lasciarle così?")
                .contains("name=\"risposta\" value=\"lascia\"").contains(">Lasciale così<")
                .containsPattern("name=\"risposta\"\\s+value=\"sposta\"").contains(">Spostale<")
                .doesNotContain("Conferma la riorganizzazione").doesNotContain(">Lascia così<").doesNotContain("name=\"amano\"");
        // La domanda e le due risposte al posto del bottone, in fondo al passo 2 (11/12).
        String foot = asking.substring(asking.indexOf("class=\"replan-act replan-act-two\""));
        assertThat(foot).contains("Hai spostato manualmente delle sedute").contains(">Lasciale così<").contains(">Spostale<");

        String kept = sheet(Map.of("replanText", "Sabato sono via", "replanRequest", request.answering(false),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));
        assertThat(kept).contains("<input type=\"hidden\" name=\"amano\" value=\"lascia\"")
                .contains("Le sedute che hai spostato a mano restano dove sono.").contains(">Conferma la riorganizzazione<")
                .doesNotContain("name=\"risposta\"");
    }

    @Test
    @DisplayName("dopo la domanda la soluzione scelta in «Il piano non torna» resta scelta: «Spostale» applica quella")
    void theChosenSolutionComesBack() {
        AdaptedWeek moved = longRunToSunday();
        AdaptedWeek week = new AdaptedWeek(MONDAY, moved.plan(), moved.adapted(), moved.changes(), "abc123",
                new app.myono.dto.PlanConflict("Il lungo è la seduta chiave della settimana.", List.of(
                        new app.myono.dto.PlanConflict.Option("shorten", "Accorciarlo a 16 km venerdì"),
                        new app.myono.dto.PlanConflict.Option("accept", "Accettare la settimana più leggera"))));
        Map<String, Object> model = new java.util.HashMap<>(Map.of("replanText", "Sabato sono via", "replanAskHand", true,
                "replanRequest", new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(week, true)));

        assertThat(sheet(model)).as("senza una scelta, la prima").containsPattern("value=\"shorten\"[^>]*checked");
        model.put("conflictChoice", "accept");
        String sheet = sheet(model);
        assertThat(sheet).containsPattern("value=\"accept\"[^>]*checked")
                .doesNotContainPattern("value=\"shorten\"[^>]*checked");
    }

    @Test
    @DisplayName("un giorno senza cambiamenti non è un collegamento: toccarlo non ricarica la pagina e non chiude il foglio")
    void anUntouchedDayGoesNowhere() {
        // Luca, 30/10: «se io tocco l'attività di corsa del lunedì [...] esce da quella pagina lì e mi porta in un'altra
        // pagina». Il lunedì senza cambiamenti usciva con href="", che ricarica la pagina senza il foglio.
        String sheet = sheet(Map.of("replanText", "Sabato sono via", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), true)));

        assertThat(sheet).doesNotContain("href=\"\"").contains("href=\"#perche-0\"");
    }

    @Test
    @DisplayName("nessuna settimana tiene le regole: la frase, e niente «Conferma»")
    void notPossible() {
        String sheet = sheet(Map.of("replanText", "tutti i giorni no", "replanRequest",
                new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of()),
                "replanPreview", new AdaptedWeekService.Preview(longRunToSunday(), false)));

        assertThat(sheet).contains("non trovo una settimana che tenga le tue regole").doesNotContain("adapt-arc")
                .doesNotContain("Conferma la riorganizzazione").doesNotContain("data-replan-apply");
    }

    @Test
    @DisplayName("la settimana dopo: le due pastiglie, l'occhiello con le sue date, e la scelta nei due moduli")
    void theWeekAfter() {
        String sheet = sheet(Map.of("replanMonday", MONDAY.plusWeeks(1), "replanNext", true));

        assertThat(sheet).contains("La prossima settimana · 2 nov – 8 nov")
                .contains("href=\"/planned?ripianifica=&amp;settimana=0\"")
                .containsPattern("<a class=\"programme-pill replan-week\" href=\"/planned\\?ripianifica=&amp;settimana=1\"\\s+aria-current=\"page\"")
                .contains("<input type=\"hidden\" name=\"settimana\" value=\"1\"");
        assertThat(sheet(Map.of())).as("questa settimana: niente campo, la pastiglia accesa è la prima")
                .doesNotContain("name=\"settimana\"").contains("Questa settimana · 26 ott – 1 nov");
    }

    @Test
    @DisplayName("aperto, il foglio copre tutto lo schermo: dietro non si vede la pagina, e senza script resta il pannello")
    void theSheetCoversTheScreen() throws Exception {
        // Luca, 07/11: «Questa schermata deve aprirsi tutta e coprire tutto lo schermo, non che ci scorre dietro l'altra
        // schermata». Dal 30/10 il velo era trasparente perché si leggesse la settimana dietro («Deve vedersi in chiaro la
        // settimana»): la settimana ora è nel foglio (theWeekIsAboveTheDays). Nell'ordine della pagina: app.css, checkin.css.
        java.nio.file.Path dir = java.nio.file.Path.of("src/main/resources/static/css");
        Cascade css = Cascade.ofText(java.nio.file.Files.readString(dir.resolve("app.css")) + "\n"
                + java.nio.file.Files.readString(dir.resolve("checkin.css")));
        List<Cascade.El> sheet = Cascade.chain("html", "body", "dialog.checkin-dialog.replan-sheet");
        List<Cascade.El> modal = Cascade.chain("html", "body", "dialog.checkin-dialog.replan-sheet[modal]");
        List<Cascade.El> another = Cascade.chain("html", "body", "dialog.checkin-dialog[modal]");

        assertThat(css.winner(sheet, "background", Cascade.Context.PHONE, "::backdrop").value())
                .as("dietro, il fondo della pagina pieno").isEqualTo("var(--bg)");
        assertThat(css.winner(modal, "height", Cascade.Context.PHONE).value()).isEqualTo("100dvh");
        assertThat(css.winner(modal, "max-height", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(modal, "border-radius", Cascade.Context.PHONE).value()).isEqualTo("0");
        assertThat(css.winner(another, "height", Cascade.Context.PHONE)).as("gli altri fogli restano fogli dal basso")
                .isNull();
        assertThat(css.winner(sheet, "background", Cascade.Context.PHONE).value())
                .as("il 99% di --panel sul fondo pieno").contains("var(--bg)");
    }

    @Test
    @DisplayName("si arriva alla settimana, e il foglio sta dopo di lei: senza script il pannello e' sotto i giorni")
    void itLandsOnTheWeek() {
        String page = AgendaPages.planned(model -> {
            model.put("openSheet", "replan");
            model.put("replanMonday", MONDAY);
            model.putIfAbsent("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        assertThat(page.indexOf("id=\"ripianifica\"")).as("il foglio dopo la carta della settimana")
                .isGreaterThan(page.indexOf("id=\"settimana\""));
        assertThat(page.indexOf("class=\"card agenda-month-card\"")).as("il mese sopra a tutti e due (06/11)")
                .isLessThan(page.indexOf("id=\"settimana\""));
    }

    @Test
    @DisplayName("la home: «Ripianifica la settimana» sotto le colonne, prima della gara, porta al foglio")
    void theHomeCommand() throws Exception {
        String home = new HomePages().render(Map.of());

        assertThat(home).contains("class=\"btn btn-secondary week-replan\"")
                .contains("href=\"/planned?ripianifica=#settimana\"").contains("Riorganizza la settimana")
                .doesNotContain("Ripianifica la settimana");
        assertThat(home.indexOf("week-replan")).as("prima delle date segnate")
                .isLessThan(home.indexOf("id=\"date-segnate\""));
    }

    @Test
    @DisplayName("la casella ha il microfono, nell'angolo; «Vedi proposta» non è più dentro (Luca, 04/11 e 11/12)")
    void theBoxSpeaks() throws Exception {
        String sheet = sheet(Map.of());
        int form = sheet.indexOf("<form id=\"ripianifica-testo\"");
        String box = sheet.substring(form, sheet.indexOf("</form>", form));

        assertThat(box).as("«deve esserci [...] anche il microfono per parlare»")
                .containsPattern("(?s)<span class=\"replan-field replan-field-solo\">\\s*<textarea id=\"ripianifica-parole\".*?</textarea>"
                        + "\\s*<button type=\"button\" class=\"replan-mic\" data-dictate hidden[^>]*aria-label=\"Detta cosa cambia\""
                        + "[^>]*data-listening-label=\"Smetti di dettare\".*?</button>\\s*</span>")
                // 11/12: «Il bottone messo dentro la input mi dà l'impressione che devo per forza compilare il testo».
                .doesNotContain("type=\"submit\"");

        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        int rule = css.indexOf("\n.replan-field .replan-mic {");
        assertThat(rule).as("il microfono si tiene premuto: niente scorrimento sotto al dito").isPositive();
        assertThat(css.substring(rule, css.indexOf('}', rule))).contains("touch-action: none");

        String js = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"));
        assertThat(js).as("niente più un bottone che fa parlare un altro").doesNotContain("data-sheet-save-proxy");
    }
}
