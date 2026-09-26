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
 * <b>Una seduta nuova si scrive nel foglio «Nuova seduta», a due passi, su {@code /programmazione}.</b>
 *
 * <p>Il mock 04 fa del modulo lungo di {@code /programmazione} un foglio a due passi: prima che cosa
 * e quando, con tasti grandi (le tre discipline, i giorni, l'ora); poi i numeri, la scheda e la nota.
 * Il mock lo apre dall'agenda; la richiesta scritta di Luca (14/09) no — <i>«attività programmate:
 * apre il calendario del mese e mostra la tua settimana con spostamento o cancellazione; programma una
 * settimana: … lascia la possibilità di … inserire attività manualmente»</i> — quindi il foglio vive su
 * {@code /programmazione}, e il {@code +} di un giorno e la casella libera del mese ci portano con il
 * giorno dentro, come portavano al modulo (decisioni del 26/09).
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
    @DisplayName("su /programmazione il comando apre il foglio, e senza script ci porta con ?nuova")
    void theCommandOpensTheSheet() {
        String page = AgendaPages.weekly(model -> { });

        String command = AgendaPages.element(page, "id=\"nuova-seduta\"");
        assertThat(command).startsWith("<a").contains("data-sheet-open=\"new-session\"")
                .contains("href=\"/programmazione?nuova=#nuova-seduta\"")
                .contains("Programma una seduta");
        assertThat(count(page, "<dialog[^>]*id=\"new-session\"")).as("un foglio solo").isEqualTo(1);
        assertThat(page).as("il modulo lungo non c'è più").doesNotContain("planned-form");
    }

    @Test
    @DisplayName("un modulo, due passi, tre discipline con la loro sagoma, la prima già scelta")
    void oneFormTwoStepsThreeDisciplines() {
        String sheet = sheet(AgendaPages.weekly(model -> { }));

        String form = AgendaPages.element(sheet, "id=\"new-session-form\"");
        assertThat(form).contains("action=\"/planned\"").contains("method=\"post\"")
                .contains("data-event-steps").contains("data-event-steps-all")
                .containsPattern("class=\"programme-setup event-sheet-form\"");
        assertThat(count(form, "<fieldset class=\"event-step\"")).isEqualTo(2);
        List<String> sports = matches(form, "<label class=\"programme-pill\">\\s*<input type=\"radio\" name=\"sport\"[^>]*>.*?</label>");
        assertThat(sports).hasSize(3);
        assertThat(sports.get(0)).contains("value=\"RUNNING\"").contains("checked");
        assertThat(sports.get(1)).contains("value=\"WALKING\"").doesNotContain("checked");
        assertThat(sports.get(2)).contains("value=\"STRENGTH\"");
        assertThat(sports).allSatisfy(pill -> assertThat(pill).contains("<svg"));
    }

    @Test
    @DisplayName("le pastiglie dei giorni sono i giorni non passati; il giorno vero è il campo data, uno solo")
    void theDayPillsAreTheDaysStillAhead() {
        String sheet = sheet(AgendaPages.weekly(model -> model.put("chosenDay", OGGI.plusDays(2).toString())));

        List<String> pills = matches(sheet, "<input type=\"radio\" name=\"dayPick\"[^>]*>");
        assertThat(pills).as("mercoledì, giovedì, venerdì, sabato, domenica").hasSize(5);
        assertThat(String.join("", pills))
                .doesNotContain("value=\"" + LUNEDI + "\"")
                .doesNotContain("value=\"" + LUNEDI.plusDays(1) + "\"");
        assertThat(pills).as("le pastiglie non partono con il modulo")
                .allSatisfy(pill -> assertThat(pill).contains("form=\"new-session-picks\""));
        assertThat(pills.get(2)).as("venerdì, il giorno scelto").contains("checked");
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
        String sheet = sheet(AgendaPages.weekly(model -> model.put("openSheet", "new-session")));

        assertThat(sheet).containsPattern("<a class=\"orb-x\" data-sheet-close[^>]*href=\"/programmazione\"");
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
        String page = AgendaPages.weekly(model -> {
            model.put("newSessionError", "planned.error.distance");
            model.put("openSheet", "new-session");
        });

        assertThat(sheet(page)).contains("I chilometri devono");
        assertThat(page.indexOf("I chilometri devono"))
                .as("e solo lì, non in cima alla pagina")
                .isEqualTo(page.lastIndexOf("I chilometri devono"));
    }

    @Test
    @DisplayName("sull'agenda il + di ogni giorno e la casella libera del mese portano al foglio con il giorno")
    void theAgendaLeadsToTheSheetWithTheDay() {
        String page = AgendaPages.planned(model -> { });

        List<String> pluses = matches(page, "<a class=\"agenda-add\"[^>]*>");
        assertThat(pluses).as("i cinque giorni non passati").hasSize(5);
        assertThat(pluses.get(0)).contains("href=\"/programmazione?nuova=" + OGGI + "#nuova-seduta\"");
        assertThat(page).as("una casella libera del mese")
                .contains("href=\"/programmazione?nuova=" + OGGI.plusDays(1) + "#nuova-seduta\"");
        assertThat(page).as("il foglio non sta sull'agenda").doesNotContain("id=\"new-session\"")
                .doesNotContain("/programmazione?day=");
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
