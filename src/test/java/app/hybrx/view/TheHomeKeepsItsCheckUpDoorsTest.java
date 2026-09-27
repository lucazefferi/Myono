package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DailyCheckInForm;

/**
 * <b>Le porte della home restano quelle di prima</b> (taglio 7, 26/09): il ridisegno di {@code /check-up}
 * riscrive la carta e il foglio che la home e la pagina condividono (un frammento solo), e la home non è
 * nel taglio. Il foglio arrivato sulla home si chiude con il bottone che lo chiude lì, non con il
 * collegamento a {@code /check-up}, e non toglie niente dall'indirizzo; le due porte portano ancora a
 * {@code /check-up?compila=true} per chi non ha lo script; e ogni classe che la home disegna ha ancora la
 * sua regola nel foglio di stile - la potatura del taglio non si porta via niente della home.
 */
class TheHomeKeepsItsCheckUpDoorsTest {

    @Test
    @DisplayName("la pastiglia e la riga di «Oggi»: collegamenti veri a ?compila, con la porta per lo script")
    void theTwoDoors() {
        String door = TemplatePages.view("fragments/daily-check-in :: door", home());
        assertThat(door).startsWith("<div class=\"checkin-door\"");
        assertThat(TemplatePages.element(door, "class=\"checkin-state\"")).startsWith("<a")
                .contains("href=\"/check-up?compila=true\"").contains("data-checkin-open");

        String row = TemplatePages.view("fragments/daily-check-in :: row", home());
        assertThat(row).startsWith("<li class=\"record-tile\"");
        assertThat(TemplatePages.element(row, "class=\"record-open\"")).contains("href=\"/check-up?compila=true\"")
                .contains("data-checkin-open");
    }

    @Test
    @DisplayName("il foglio sulla home: chiuso, la X è il bottone, niente da togliere dall'indirizzo, manda a /check-in")
    void theSheetOnTheHome() {
        String door = TemplatePages.view("fragments/daily-check-in :: door", home());
        String dialog = TemplatePages.element(door, "class=\"checkin-dialog\"");

        String open = dialog.substring(0, dialog.indexOf('>'));
        assertThat(open).doesNotContain("open=").doesNotContain("data-sheet-autoopen");
        assertThat(TemplatePages.element(dialog, "checkin-close")).startsWith("<button").contains("data-checkin-close");
        assertThat(dialog).contains("action=\"/check-in\"").doesNotContain("data-arrive-here");
    }

    @Test
    @DisplayName("ogni classe che la home disegna del check-up ha ancora la sua regola")
    void everyClassOfTheDoorsIsStillStyled() throws IOException {
        String css = (read("app.css") + read("checkin.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        Set<String> classes = new LinkedHashSet<>();
        for (String fragment : new String[] {"door", "row"}) {
            String html = TemplatePages.view("fragments/daily-check-in :: " + fragment, home());
            Matcher attribute = Pattern.compile("class=\"([^\"]+)\"").matcher(html);
            while (attribute.find()) {
                for (String name : attribute.group(1).split("\\s+")) {
                    if (name.startsWith("checkin-") || name.startsWith("record-")) {
                        classes.add(name);
                    }
                }
            }
        }
        assertThat(classes).contains("checkin-state", "checkin-state-dot", "checkin-dialog", "record-open");
        classes.removeAll(NAMES_ONLY);
        for (String name : classes) {
            assertThat(Pattern.compile("\\." + Pattern.quote(name) + "(?![-\\w])").matcher(css).find())
                    .as("«.%s» è sulla home e non ha più una regola", name).isTrue();
        }
    }

    /**
     * I nomi che non hanno mai avuto una regola: il gruppo dei DOMS nel foglio si chiama così per chi legge
     * il markup, e il suo aspetto è quello di ogni {@code .checkin-metric}.
     */
    private static final Set<String> NAMES_ONLY = Set.of("checkin-doms");

    private static Map<String, Object> home() {
        Map<String, Object> model = new HashMap<>();
        model.put("checkInForm", new DailyCheckInForm());
        model.put("dailyCheckIn", null);
        return model;
    }

    private static String read(String sheet) throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/" + sheet), StandardCharsets.UTF_8);
    }
}
