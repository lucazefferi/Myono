package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>«Imposta i miei obiettivi» sta subito sotto le quattro barre</b>, sulla home e su {@code /diet}, fuori da ogni piega.
 *
 * <p>Luca, 06/10, con la cattura di {@code /diet} e poi con quella del monitor della home: <i>«Rimetti comandi per impostare
 * manualmente i cap dei macro»</i>, <i>«Anche in homepage»</i>, <i>«Anche in Homepage qua»</i>. La riga c'era, ma non si vedeva:
 * sulla home dentro la piega chiusa di «Dettagli alimentazione» (dal 30/09), su {@code /diet} in fondo alla pagina, sotto i
 * pasti. Ora sta sotto le tessere dei tetti che scrive, una volta per pagina, e apre lo stesso foglio di prima.
 */
class TheTargetsAreSetUnderTheBarsTest {

    private static final String OPENER = "data-sheet-open=\"obiettivi\"";

    private static String monitor(String page) {
        return TemplatePages.element(page, "<div id=\"nutrition\" class=\"nutrition-page\"");
    }

    @Test
    @DisplayName("sulla home e su /diet la riga degli obiettivi e' una, fra le barre e i comandi del cibo, e fuori da ogni piega")
    void underTheBars() throws Exception {
        // Dal 02/11 sulla home gli obiettivi sono un'opzione dentro «Dettagli alimentazione» (dal 01/12 sotto i due comandi; Luca,
        // «imposta i tuoi obiettivi diventa un'opzione dentro la card dettagli alimentazione»): qui la pagina del cibo, e la
        // home nella prova sotto.
        Map<String, String> pages = Map.of(
                "/diet", monitor(BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model())));
        pages.forEach((foodPage, monitor) -> {
            assertThat(monitor).as(foodPage).isNotEmpty();
            assertThat(count(monitor, OPENER)).as("%s: un comando degli obiettivi", foodPage).isEqualTo(1);

            int opener = monitor.indexOf(OPENER);
            String bars = TemplatePages.element(monitor, "<ul class=\"macro-rings\"");
            int barsEnd = monitor.indexOf(bars) + bars.length();
            assertThat(opener).as("%s: sotto i tre anelli (01/12; erano le quattro barre)", foodPage).isGreaterThan(barsEnd);
            assertThat(opener).as("%s: sopra «Registra un pasto» e «Come sto andando finora?»", foodPage)
                    .isLessThan(monitor.indexOf("class=\"nutrition-actions\""));
            int row = monitor.lastIndexOf("<div class=\"nutrition-more\"", opener);
            assertThat(row).as("%s: la riga degli obiettivi", foodPage).isBetween(barsEnd, opener);
            // The view of the figures ends with the rings here: the box of the meal that closes it is the Home's (29/12).
            assertThat(monitor.substring(barsEnd, row).replaceAll("(?s)<!--.*?-->", "").strip())
                    .as("%s: subito sotto, senza niente in mezzo", foodPage).isEqualTo("</div>");

            String before = monitor.substring(0, opener);
            assertThat(count(before, "<details")).as("%s: in vista, non dentro a una piega", foodPage)
                    .isEqualTo(count(before, "</details>"));

            assertThat(TemplatePages.whole(monitor, row)).as("%s: senza script il collegamento torna alla pagina con il foglio aperto", foodPage)
                    .contains("href=\"" + foodPage + "?obiettivi=true#obiettivi\"")
                    .contains("Imposta i miei obiettivi").contains("Calcolati da peso, altezza ed età");
            assertThat(monitor).as("%s: il foglio che apre", foodPage).contains("id=\"obiettivi\"");
        });
    }

    @Test
    @DisplayName("sulla home gli obiettivi sono un'opzione nella tessera «Dettagli alimentazione», sotto i due comandi")
    void onTheHomeInsideTheDetails() throws Exception {
        String monitor = monitor(new HomePages().render(Map.of()));
        assertThat(count(monitor, OPENER)).as("un comando degli obiettivi").isEqualTo(1);
        String fold = TemplatePages.element(monitor, "<details class=\"nutrition-fold\"");
        assertThat(fold).contains(OPENER).contains("href=\"/dashboard?obiettivi=true#obiettivi\"");
        String tile = TemplatePages.whole(fold, fold.lastIndexOf("<a class=\"food-tile\""));
        assertThat(tile).as("la tessera si legge per intero: un aria-label nasconderebbe le calorie (01/01)")
                .contains(OPENER).contains(">Obiettivi</span>").contains("food-tile-figure").doesNotContain("aria-label");
        // Dal 01/12 sotto i due comandi (il mock del box: «I bottoni portalo sopra e dettagli alimentazione portalo sotto»).
        assertThat(monitor.indexOf(fold)).as("sotto «Registra un pasto» e «Come sto andando?»")
                .isGreaterThan(monitor.indexOf("class=\"nutrition-actions\""));
        assertThat(monitor).as("il foglio che apre").contains("id=\"obiettivi\"");
    }

    /**
     * <b>Dentro al foglio, «Obiettivo di peso»</b> (Luca, 06/10: <i>«Imposta i miei obiettivi > dopo averlo aperto metti dentro
     * un comando "obiettivo di peso" che rimandi alla sezione apposita»</i>): una riga che porta alla carta del peso della pagina
     * degli obiettivi, la stessa ancora della riga «Peso obiettivo» di {@code /weight}. Un collegamento, non un bottone del
     * modulo: toccarla non salva i tetti.
     */
    @Test
    @DisplayName("nel foglio degli obiettivi una riga «Obiettivo di peso» porta alla carta del peso degli obiettivi")
    void theWeightGoalIsOneTapAway() throws Exception {
        for (String page : List.of(new HomePages().render(Map.of()),
                BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model()))) {
            String sheet = TemplatePages.element(page, "<dialog class=\"checkin-dialog\" id=\"obiettivi\"");
            String form = TemplatePages.element(sheet, "<form class=\"checkin-form cockpit\"");
            assertThat(form).contains("Obiettivo di peso").contains("Si imposta negli obiettivi");
            String row = TemplatePages.whole(form, form.lastIndexOf("<a ", form.indexOf("Obiettivo di peso")));
            assertThat(row).as("un collegamento alla carta del peso, che non invia il modulo")
                    .startsWith("<a class=\"record-open\" href=\"/goals#goals-weight\"")
                    .doesNotContain("<button").doesNotContain("type=\"submit\"");
        }
        String goals = Files.readString(Path.of("src/main/resources/templates/user/goals.html"), StandardCharsets.UTF_8);
        assertThat(TemplatePages.element(goals, "id=\"goals-weight\""))
                .as("l'ancora c'e' sulla pagina degli obiettivi, ed e' la carta del peso").contains("goals.category.weight");
    }

    /**
     * La riga e' una tessera del cibo come quella dei sette giorni, chiesto alla cascata sulla catena vera: si disegna con e
     * senza script, con il fianco da due e il filo di luce del bento.
     */
    @Test
    @DisplayName("la cascata: la riga si disegna con e senza script, con la faccia delle righe del cibo")
    void theCascadeDrawsIt() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> container = chain(Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "section.nutrition-today"), "div.nutrition-more");
        List<Cascade.El> tile = chain(chain(container, "ul.record-list"), "li.record-tile.body-row");
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            for (List<Cascade.El> part : List.of(container, tile)) {
                Cascade.Winner display = css.winner(part, "display", where);
                assertThat(display == null ? "block" : display.value()).as("%s", part).isNotEqualTo("none");
            }
            assertThat(css.winner(tile, "box-shadow", where).value().replaceAll("\\s+", " "))
                    .as("il fianco da due e il filo di luce").startsWith("var(--edge-lit), var(--lift-edge),");
        }
    }

    private static List<Cascade.El> chain(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }

    private static int count(String text, String what) {
        Matcher found = Pattern.compile(Pattern.quote(what)).matcher(text);
        int n = 0;
        while (found.find()) {
            n++;
        }
        return n;
    }
}
