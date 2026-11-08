package app.hybrx.view;

import static app.hybrx.view.AgendaPages.LUNEDI;
import static app.hybrx.view.AgendaPages.OGGI;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Una seduta nuova si scrive nel foglio «Nuova seduta», a due passi, sull'agenda.</b>
 *
 * <p>Il mock 04 fa del modulo lungo di {@code /programmazione} un foglio a due passi: prima che cosa
 * e quando, con tasti grandi (le tre discipline, i giorni, l'ora); poi i numeri, la scheda e la nota.
 * Dal 26/09 viveva su {@code /programmazione}, dove la richiesta di Luca del 14/09 aveva messo
 * l'inserimento a mano; dal 09/10 quella pagina se ne va (L7, decisione 13: <i>«voglio togliere la funzione
 * programma settimana, si fa tutto tramite piani»</i>) e il foglio sta sull'agenda, dove il mock lo apriva: il
 * {@code +} di un giorno e la casella libera del mese lo aprono con il giorno dentro, la riga «Programma una
 * seduta» senza.
 *
 * <p>Le regole che il foglio tiene:
 * <ul>
 *   <li><i>«all'indietro non si programma, e un comando che rifiuta ogni pressione è peggio di nessun
 *       comando»</i>: le pastiglie dei giorni sono i soli giorni non passati della settimana (il mock
 *       li toccava tutti e sette);</li>
 *   <li>un campo solo per il giorno, la data che il server legge: le pastiglie sono una scorciatoia
 *       che lo scrive, e non partono con il modulo;</li>
 *   <li><i>«permettere di inserire solo allenamento di corsa camminata e palestra»</i>: tre pastiglie,
 *       da {@code SportType.plannable()};</li>
 *   <li>senza script funziona: i due passi si vedono, il campo data c'è, e la X che chiude il foglio
 *       mandato aperto è un collegamento.</li>
 * </ul>
 */
class ANewSessionIsASheetTest {

    @Test
    @DisplayName("sull'agenda «Programma una seduta» apre il foglio, e senza script ci porta con ?nuova")
    void theRowOpensTheSheet() {
        String page = AgendaPages.planned(model -> model.put("agendaWeek",
                AgendaPages.settimana(AgendaPages.corsa(OGGI.plusDays(1)))));

        // Dal 26/10 il comando pieno sotto i giorni (mock A), non piu' una riga della carta sotto.
        String command = AgendaPages.element(page, "class=\"btn btn-primary agenda-new\"");
        assertThat(command).startsWith("<a").contains("data-sheet-open=\"new-session\"")
                .as("senza script ricarica l'agenda alla stessa settimana e allo stesso mese, col foglio aperto")
                .contains("href=\"/planned?nuova=&amp;settimana=0&amp;mese=0#new-session\"")
                .contains("Programma una seduta");
        assertThat(count(page, "<dialog[^>]*id=\"new-session\"")).as("un foglio solo").isEqualTo(1);
        assertThat(count(page, "data-sheet-open=\"new-session\"")).as("e un comando solo, oltre ai + dei giorni")
                .isEqualTo(1);

        String empty = AgendaPages.planned(model -> { });
        assertThat(empty).as("a settimana vuota la riga sta in cima, sotto la frase, e non due volte")
                .doesNotContain("id=\"nuova-seduta\"");
        assertThat(count(empty, "data-sheet-open=\"new-session\"")).isEqualTo(1);
        assertThat(page).as("il modulo lungo non c'è più").doesNotContain("planned-form");
        assertThat(css())
                .as("e nemmeno le sue regole: una regola per un elemento che non esiste è codice morto")
                .doesNotContainPattern("\\.planned-form(?![-\\w])");
    }

    @Test
    @DisplayName("un modulo, due passi, ogni disciplina con la sua sagoma, la prima già scelta")
    void oneFormTwoStepsEveryDiscipline() {
        String sheet = sheet(AgendaPages.planned(model -> { }));

        String form = AgendaPages.element(sheet, "id=\"new-session-form\"");
        assertThat(form).contains("action=\"/planned\"").contains("method=\"post\"")
                .contains("data-event-steps").contains("data-event-steps-all")
                .containsPattern("class=\"programme-setup event-sheet-form\"");
        assertThat(count(form, "<fieldset class=\"event-step\"")).isEqualTo(2);
        List<String> sports = matches(form, "<label class=\"programme-pill\">\\s*<input type=\"radio\" name=\"sport\"[^>]*>.*?</label>");
        // Dal 03/10 tutte le dichiarabili, nel loro ordine, ognuna con la sua sagoma (prima tre, e tutto quello che
        // non era corsa o camminata prendeva il manubrio).
        // E in fondo «Altro», lo sport scritto col suo nome (08/11), con il campo del nome che chiede solo lei.
        assertThat(sports).hasSize(app.hybrx.model.SportType.plannable().size() + 1);
        assertThat(sports.get(sports.size() - 1)).contains("value=\"OTHER\"");
        assertThat(form).contains("data-asked-by=\"OTHER\"").contains("name=\"sportName\"");
        assertThat(sports.get(0)).contains("value=\"RUNNING\"").contains("checked");
        assertThat(sports.subList(1, sports.size())).allSatisfy(pill -> assertThat(pill).doesNotContain("checked"));
        for (int i = 0; i < sports.size(); i++) {
            String sport = i < app.hybrx.model.SportType.plannable().size()
                    ? app.hybrx.model.SportType.plannable().get(i).name() : "OTHER";
            assertThat(sports.get(i)).contains("value=\"" + sport + "\"").contains("<svg");
        }
        String hyrox = sports.get(app.hybrx.model.SportType.plannable().indexOf(app.hybrx.model.SportType.HYROX));
        String gym = sports.get(app.hybrx.model.SportType.plannable().indexOf(app.hybrx.model.SportType.STRENGTH));
        assertThat(hyrox.substring(hyrox.indexOf("<svg"), hyrox.indexOf("</svg>")))
                .as("Hyrox ha la sua sagoma, non quella della palestra")
                .isNotEqualTo(gym.substring(gym.indexOf("<svg"), gym.indexOf("</svg>")));
    }

    @Test
    @DisplayName("le pastiglie dei giorni sono i giorni non passati; il giorno vero è il campo data, uno solo")
    void theDayPillsAreTheDaysStillAhead() {
        String sheet = sheet(AgendaPages.planned(model -> model.put("chosenDay", OGGI.plusDays(2).toString())));

        List<String> pills = matches(sheet, "<input type=\"radio\" name=\"dayPick\"[^>]*>");
        assertThat(pills).as("mercoledì, giovedì, venerdì, sabato, domenica").hasSize(5);
        assertThat(String.join("", pills))
                .doesNotContain("value=\"" + LUNEDI + "\"")
                .doesNotContain("value=\"" + LUNEDI.plusDays(1) + "\"");
        assertThat(pills).as("le pastiglie non partono con il modulo, e dicono quale campo data scrivono")
                .allSatisfy(pill -> assertThat(pill).contains("form=\"new-session-picks\"")
                        .contains("data-day-field=\"new-session-day\""));
        assertThat(pills.get(2)).as("venerdì, il giorno scelto").contains("checked");
        assertThat(pills.stream().filter(pill -> pill.matches("(?s).*\\schecked[\\s=>].*")))
                .as("e solo lei: oggi non si accende da sé accanto al giorno scelto")
                .hasSize(1);
        assertThat(sheet).as("oggi si chiama oggi").containsPattern("<i>oggi</i>\\s*<b>7</b>");

        List<String> days = matches(sheet, "<input[^>]*name=\"day\"[^>]*>");
        assertThat(days).hasSize(1);
        assertThat(days.get(0)).contains("type=\"date\"").contains("required")
                .contains("value=\"" + OGGI.plusDays(2) + "\"");
        assertThat(sheet).contains("Un altro giorno");
    }

    @Test
    @DisplayName("la X è un collegamento che chiude senza script; i comandi in fondo mandano il modulo")
    void theCrossAndTheFoot() {
        String sheet = sheet(AgendaPages.planned(model -> model.put("openSheet", "new-session")));

        assertThat(sheet).as("dall'agenda chiude, e senza script torna alla stessa settimana")
                .containsPattern("<a class=\"orb-x\" data-sheet-close[^>]*href=\"/planned\\?settimana=0&amp;mese=0\"");
        // Aperto dalla home (06/10) la X riporta la', anche con lo script: un collegamento e basta.
        String fromHome = sheet(AgendaPages.planned(model -> {
            model.put("openSheet", "new-session");
            model.put("newSessionClose", "/dashboard#sezione-programma");
        }));
        String cross = AgendaPages.element(fromHome, "class=\"orb-x\"");
        assertThat(cross.substring(0, cross.indexOf('>'))).contains("href=\"/dashboard#sezione-programma\"")
                .doesNotContain("data-sheet-close");
        assertThat(sheet).containsPattern("<button[^>]*data-event-back[^>]*hidden");
        assertThat(sheet).containsPattern("<button[^>]*data-event-next[^>]*hidden");
        String submit = AgendaPages.element(sheet, "data-event-build");
        assertThat(submit).contains("form=\"new-session-form\"").contains("Programma");
        assertThat(submit.substring(0, submit.indexOf('>')))
                .as("senza script e' il comando che si vede")
                .doesNotContainPattern("\\shidden[\\s>=]");
    }

    @Test
    @DisplayName("un invio respinto torna con la frase dentro al foglio")
    void theErrorIsInsideTheSheet() {
        String page = AgendaPages.planned(model -> {
            model.put("newSessionError", "planned.error.distance");
            model.put("openSheet", "new-session");
        });

        assertThat(sheet(page)).contains("I chilometri devono");
        assertThat(page.indexOf("I chilometri devono"))
                .as("e solo lì, non in cima alla pagina")
                .isEqualTo(page.lastIndexOf("I chilometri devono"));
    }

    @Test
    @DisplayName("respinto, il foglio torna con tutti i campi scritti e sul passo del campo sbagliato")
    void aRefusedSheetComesBackAsItWasWritten() {
        String sheet = sheet(AgendaPages.planned(model -> {
            model.put("newSessionError", "planned.error.distance");
            model.put("openSheet", "new-session");
            model.put("chosenDay", OGGI.plusDays(4).toString());
            model.put("newSession", new app.hybrx.dto.PlannedSessionForm(OGGI.plusDays(4).toString(),
                    "07:15", "WALKING", "900", "50", null, "lungo lento"));
            model.put("newSessionStep", 2);
        }));

        List<String> sports = matches(sheet, "<input type=\"radio\" name=\"sport\"[^>]*>");
        assertThat(sports.stream().filter(one -> one.matches(".*\\schecked[\\s=>].*")).toList())
                .as("la camminata scelta, e non la corsa rimessa di nascosto")
                .singleElement().asString().contains("value=\"WALKING\"");
        assertThat(matches(sheet, "<input[^>]*id=\"new-session-time\"[^>]*>").get(0)).contains("value=\"07:15\"");
        assertThat(matches(sheet, "<input[^>]*id=\"new-session-distance\"[^>]*>").get(0)).contains("value=\"900\"");
        assertThat(matches(sheet, "<input[^>]*id=\"new-session-duration\"[^>]*>").get(0)).contains("value=\"50\"");
        assertThat(matches(sheet, "<input[^>]*id=\"new-session-note\"[^>]*>").get(0)).contains("value=\"lungo lento\"");
        assertThat(matches(sheet, "<input[^>]*id=\"new-session-day\"[^>]*>").get(0))
                .contains("value=\"" + OGGI.plusDays(4) + "\"");
        assertThat(AgendaPages.element(sheet, "id=\"new-session-form\"").substring(0, 300))
                .as("i chilometri stanno nel passo 2: lo script apre il foglio li'")
                .contains("data-event-step-open=\"2\"");

        String fresh = sheet(AgendaPages.planned(model -> model.put("openSheet", "new-session")));
        assertThat(AgendaPages.element(fresh, "id=\"new-session-form\"").substring(0, 300))
                .doesNotContain("data-event-step-open");
    }

    /**
     * Tre comportamenti del foglio li fa lo script, e il progetto non ha un banco che esegua il
     * JavaScript: il comportamento vero si guarda nel browser (skill controllo-ui). Qui si tiene che
     * lo script legga quello che il server scrive, cosi' che smettere di leggerlo vada rosso: il
     * parametro da togliere dall'indirizzo, le pastiglie che scrivono il campo data, i passi sempre
     * tutti e due, e il passo da cui ripartire dopo un rifiuto.
     */
    @Test
    @DisplayName("lo script legge quello che il foglio gli dice")
    void theScriptReadsWhatTheSheetSays() throws java.io.IOException {
        String js = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"))
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
        String open = js.substring(js.indexOf("function apriQuelloMarcato()"),
                js.indexOf("if (document.readyState === 'loading')"));
        assertThat(open).contains("getAttribute('data-sheet-autoopen-drop')")
                .contains("searchParams.delete(via)")
                .containsPattern("history\\.replaceState\\([^;]*qui\\.search");
        String pills = js.substring(js.indexOf("function accendi(campo)"));
        assertThat(pills.substring(0, pills.indexOf("})();")))
                .as("il campo lo dice la pastiglia (data-day-field): le pastiglie sono anche quelle del foglio «Quando»"
                        + " di ogni seduta dell'agenda, dal 06/10")
                .contains("getAttribute('data-day-field')").doesNotContain("'new-session-day'")
                .contains("campo.value = scelta.value;")
                .contains("pastiglia.checked = pastiglia.value === campo.value;");
        String steps = js.substring(js.indexOf("function quanti(form)"));
        assertThat(steps.substring(0, steps.indexOf("function foglioDi(form)")))
                .contains("form.hasAttribute('data-event-steps-all') ? passi(form).length : 1");
        assertThat(steps).contains("getAttribute('data-event-step-open')");
    }

    @Test
    @DisplayName("sull'agenda il + di ogni giorno e la casella libera del mese aprono il foglio con il giorno")
    void theAgendaLeadsToTheSheetWithTheDay() {
        String page = AgendaPages.planned(model -> { });

        List<String> pluses = matches(page, "<a class=\"agenda-add\"[^>]*href=\"([^\"]*)\"").stream()
                .map(tag -> tag.replaceAll("(?s).*href=\"([^\"]*)\"$", "$1"))
                .toList();
        assertThat(pluses)
                .as("i cinque giorni non passati, ognuno col suo giorno: il primo è anche oggi, e un +"
                        + " che portasse sempre a oggi passava")
                .containsExactly(java.util.stream.IntStream.range(0, 5)
                        .mapToObj(n -> "/planned?nuova=" + OGGI.plusDays(n) + "&amp;settimana=0&amp;mese=0#new-session")
                        .toArray(String[]::new));
        assertThat(page).as("una casella libera del mese")
                .contains("href=\"/planned?nuova=" + OGGI.plusDays(1) + "&amp;settimana=0&amp;mese=0#new-session\"");
        assertThat(page).as("il foglio sta sull'agenda, e nessun collegamento porta piu' altrove")
                .contains("id=\"new-session\"").doesNotContain("/programmazione?nuova");
    }

    private static String css() {
        try {
            return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                    .replaceAll("(?s)/\\*.*?\\*/", "");
        } catch (java.io.IOException unreadable) {
            throw new java.io.UncheckedIOException(unreadable);
        }
    }

    private static String sheet(String page) {
        return AgendaPages.element(page, "id=\"new-session\"");
    }

    private static int count(String text, String regex) {
        return matches(text, regex).size();
    }

    private static List<String> matches(String text, String regex) {
        List<String> found = new ArrayList<>();
        Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(text);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }
}
