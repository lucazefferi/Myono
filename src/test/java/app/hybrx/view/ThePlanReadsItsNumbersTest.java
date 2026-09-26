package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.TrainingPlanView;

/**
 * <b>La scheda in lettura dice i suoi numeri come li scrive l'atleta: «60» e «62,5», e le serie
 * contate da 1.</b>
 *
 * <p>Il README del mock fotografa la scheda di prima: <i>«una tabella per esercizio, con le serie
 * numerate 0, 1, 2 e i carichi «60.00»»</i>. Due difetti di stampa: il carico usciva com'è nella
 * colonna ({@code NUMERIC(6,2)}), e il numero della serie era la sua {@code position}. Le posizioni
 * partono da 1, ma togliere una serie lascia un buco finché non si salva ({@code removeSet} non
 * rinumera); lo «0, 1, 2» del README veniva dai dati di prova scritti a mano. Il numero è il
 * posto nell'elenco, anche nel foglio (critica della pagina, E10); il carico è il testo con la
 * virgola, come il trend e il coach (decisioni del 26/09, D14).
 *
 * <p>E <b>ogni serie resta una riga</b>, anche quattro uguali: <i>«ogni serie deve essere esplicita
 * anche se sono uguali»</i>. Il conto «N esercizi · M serie» sta sotto al titolo, e non anche accanto a
 * «Esercizi» due righe sotto.
 */
class ThePlanReadsItsNumbersTest {

    private static String read(TrainingPlanView plan) {
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));
        return nonEmpty(TemplatePages.element(page, "id=\"plan-read\""));
    }

    /** Un'assenza cercata su una stringa vuota passerebbe sempre. */
    private static String nonEmpty(String element) {
        assertThat(element).isNotEmpty();
        return element;
    }

    private static List<String> cells(String html, String cls) {
        List<String> found = new ArrayList<>();
        Matcher cell = Pattern.compile("<span class=\"" + cls + "\">([^<]*)</span>").matcher(html);
        while (cell.find()) {
            found.add(cell.group(1).strip());
        }
        return found;
    }

    @Test
    @DisplayName("il carico si legge «60» e «62,5», mai con gli zeri della colonna")
    void theLoadIsWrittenAsTheAthleteWritesIt() {
        String card = read(GymPages.daLeggere());
        List<String> values = cells(card, "plan-read-value");
        assertThat(values).contains("60", "62,5", "102,5", "17,5")
                .doesNotContain("60.00", "62.50", "62.5", "102.50", "17.5");
    }

    @Test
    @DisplayName("le serie sono contate da 1, anche da posizioni con un buco o scritte da 0")
    void theSetsAreCountedFromOne() {
        String card = read(GymPages.daLeggere());
        assertThat(cells(card, "plan-read-n"))
                .as("panca 0-3 e squat 1, 3: quattro righe e due righe")
                .containsExactly("1", "2", "3", "4", "1", "2");
    }

    @Test
    @DisplayName("nel foglio di modifica la serie dice lo stesso numero della lettura")
    void theSheetCountsTheSameWay() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.daLeggere(), null));
        String sheet = TemplatePages.element(page, "data-plan-edit-dialog");
        String live = sheet.substring(0, sheet.indexOf("<template"));
        assertThat(cells(live, "plan-set-index")).containsExactly("1", "2", "3", "4", "1", "2");
    }

    @Test
    @DisplayName("quattro serie uguali sono quattro righe, senza «×» nella tabella")
    void fourEqualSetsAreFourRows() {
        String card = read(GymPages.forzaA());
        String squat = TemplatePages.element(card, "plan-read-item");
        assertThat(cells(squat, "plan-read-n")).containsExactly("1", "2", "3");
        assertThat(nonEmpty(TemplatePages.element(squat, "plan-read-grid"))).doesNotContain("×");
    }

    @Test
    @DisplayName("il conto sta sotto al titolo, e non anche accanto a «Esercizi»")
    void theCountIsSaidOnce() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));
        String head = TemplatePages.element(page, "class=\"page-top");
        assertThat(head).contains("<h1").contains("Forza A — spinta").contains("5 esercizi · 15 serie");
        assertThat(nonEmpty(TemplatePages.element(page, "id=\"plan-read\"")))
                .doesNotContain("plan-exercise-count")
                .doesNotContain("5 esercizi");
        assertThat(page.split("<h1", -1)).as("un titolo solo").hasSize(2);
    }
}
