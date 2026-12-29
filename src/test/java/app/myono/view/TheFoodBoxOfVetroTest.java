package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.NutritionDay;

/**
 * The food box of Vetro, variant C1 (Luca, 24/12, of the proposals: «il box nero non è male ma replica il box myono dice della
 * Home», then «Alimentare variante c1 ma vanno adattati anche il bottone come sto andando e gli altri»). Each ring of a macro
 * sits inside a scale of forty notches lit up to its percentage; the meal box is the dark box of «Myono dice»; the commands
 * beside it are dark too. Bento keeps its filled glass and draws no scale.
 */
class TheFoodBoxOfVetroTest {

    private static final Cascade.Context PHONE = Cascade.Context.PHONE;

    private static List<Cascade.El> food(String style, String... rest) {
        List<String> specs = new ArrayList<>(List.of("html[data-style=" + style + "]", "body", "main.app-shell",
                "div#nutrition[data-on-home]", "section.nutrition-today"));
        specs.addAll(List.of(rest));
        return Cascade.chain(specs.toArray(String[]::new));
    }

    private static String value(Cascade.Winner winner) {
        return winner == null ? null : winner.value();
    }

    /** How many notches of a ring the server lit: the dashes of the lit circle, none when it is not drawn. */
    private static int lit(String ring) {
        assertThat(ring).as("la scala, sempre").contains(
                "<circle class=\"macro-ring-notches\" cx=\"38\" cy=\"38\" r=\"36\" pathLength=\"40\"/>");
        Matcher dashes = Pattern.compile("class=\"macro-ring-notches is-lit\"[^>]*stroke-dasharray=\"((?:\\.25 \\.75 )*)0 40\"")
                .matcher(ring);
        return dashes.find() ? dashes.group(1).length() / ".25 .75 ".length() : 0;
    }

    @Test
    @DisplayName("ogni anello ha quaranta tacche, accese fino alla sua percentuale: mai più di quaranta, e nessuna senza obiettivo")
    void theScaleIsLitUpToThePercentage() throws Exception {
        // Of 300, 150 and 70 grams: 195 is 65%, 51 is 34% (13,6 notches: fourteen, rounded as in the mock), 77 is 110%.
        Map<String, Object> day = TheCalorieBarFollowsTheBigFigureTest.cardFor(
                TheCalorieBarFollowsTheBigFigureTest.meal(1500, 195, 51, 77), 0);
        String html = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(day);

        assertThat(lit(TheCalorieBarFollowsTheBigFigureTest.row(html, "macro-carbs"))).as("65% di quaranta").isEqualTo(26);
        assertThat(lit(TheCalorieBarFollowsTheBigFigureTest.row(html, "macro-protein"))).as("34% di quaranta, arrotondato").isEqualTo(14);
        assertThat(lit(TheCalorieBarFollowsTheBigFigureTest.row(html, "macro-fat"))).as("oltre il cento: tutte, non di più").isEqualTo(40);

        Map<String, Object> noTarget = TheCalorieBarFollowsTheBigFigureTest.cardFor(
                TheCalorieBarFollowsTheBigFigureTest.meal(1500, 195, 45, 77), 0);
        noTarget.put("nutrition", new NutritionDay(LocalDate.of(2026, 9, 25),
                List.of(TheCalorieBarFollowsTheBigFigureTest.meal(1500, 195, 45, 77)),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        String bare = TheCalorieBarFollowsTheBigFigureTest.row(TheNutritionCardWarnsWhenTargetsDisagreeTest.render(noTarget), "macro-carbs");
        assertThat(lit(bare)).as("senza obiettivo la scala resta spenta").isZero();
        assertThat(bare).doesNotContain("is-lit");
    }

    @Test
    @DisplayName("la scala la disegna solo Vetro, attorno a un anello più piccolo; i nomi dei macro sono in maiuscolo senza icona")
    void theScaleIsVetros() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> dial = food("galassia", "div.nutrition-frame", "ul.macro-rings", "li.macro-ring.macro-carbs", "span.macro-ring-dial");
        assertThat(value(css.winner(dial, "--ring-side", PHONE))).as("il quadrante con la scala").isEqualTo("var(--ring, 76px)");
        assertThat(value(css.winner(dial, "width", PHONE))).isEqualTo("var(--ring-side)");
        assertThat(value(css.winner(with(dial, "svg.macro-ring-scale"), "display", PHONE))).as("Vetro la disegna").isEqualTo("block");
        assertThat(value(css.winner(with(dial, "svg"), "inset", PHONE))).as("l'anello sta dentro la scala, a ogni misura")
                .isEqualTo("calc(var(--ring-side) / 9.5)");
        for (String side : List.of("width", "height")) {
            assertThat(value(css.winner(with(dial, "svg"), side, PHONE))).as("con la sua misura scritta: con `auto` Safari la prende dal "
                    + "disegno, e il 29/12 sugli iPhone l'anello stava 10 punti fuori dalla scala").isEqualTo("calc(var(--ring-side) * 7.5 / 9.5)");
        }
        assertThat(value(css.winner(with(with(dial, "svg.macro-ring-scale"), "circle.macro-ring-notches"), "stroke-dasharray", PHONE)))
                .as("una tacca è un quarto del suo passo").isEqualTo(".25 .75");
        assertThat(css.winner(with(with(dial, "svg.macro-ring-scale"), "circle.macro-ring-notches.is-lit"), "stroke-dasharray", PHONE))
                .as("le accese le conta il server, nell'attributo: il foglio non lo copre").isNull();

        List<Cascade.El> name = food("galassia", "div.nutrition-frame", "ul.macro-rings", "li.macro-ring.macro-carbs", "span.macro-name.macro-ring-name");
        assertThat(value(css.winner(name, "text-transform", PHONE))).isEqualTo("uppercase");
        assertThat(value(css.winner(name, "font-size", PHONE))).as("anche in Home, dove una regola con l'id lo voleva a 13").isEqualTo("11px");
        assertThat(value(css.winner(with(name, "svg.ico"), "display", PHONE))).as("senza icona").isEqualTo("none");

        List<Cascade.El> bento = food("bento", "div.nutrition-frame", "ul.macro-rings", "li.macro-ring.macro-carbs", "span.macro-ring-dial");
        assertThat(value(css.winner(with(bento, "svg.macro-ring-scale"), "display", PHONE))).as("Bento no").isEqualTo("none");
        assertThat(value(css.winner(bento, "--ring-side", PHONE))).as("e il suo anello resta com'era").isEqualTo("var(--ring, 64px)");
    }

    @Test
    @DisplayName("il box del pasto è il box scuro di «Myono dice», con la fotocamera nell'accento e la freccia nel dettaglio")
    void theMealBoxIsTheDarkBox() throws IOException {
        Cascade css = Cascade.app();
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(sheet).as("il box scuro è scritto una volta").contains("--dark-box: linear-gradient(180deg, #16131a, #0f0d13);");
        String darkBox = "var(--dark-box) padding-box, var(--dark-box-lit) border-box";

        List<Cascade.El> says = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell", "div#sezione-oggi",
                "div#comment-load.box-comment", "div.ai-feedback");
        assertThat(value(css.winner(says, "background", PHONE))).as("«Myono dice»").isEqualTo(darkBox);

        List<Cascade.El> box = food("galassia", "div.nutrition-frame", "div.meal-slot", "div#pasto.meal-log");
        assertThat(value(css.winner(box, "background", PHONE))).as("il box del pasto, lo stesso").isEqualTo(darkBox);
        assertThat(value(css.winner(box, "--ink", PHONE))).as("l'inchiostro della pagina, non quello di un pieno").isEqualTo("inherit");
        List<Cascade.El> row = with(with(with(box, "form.meal-form"), "div.meal-log-body"), "div.meal-row-fields");
        List<Cascade.El> camera = with(row, "label.meal-photo");
        assertThat(value(css.winner(camera, "border-radius", PHONE))).as("la fotocamera, un anello").isEqualTo("50%");
        assertThat(value(css.winner(camera, "background", PHONE))).isEqualTo("none");
        assertThat(value(css.winner(camera, "color", PHONE))).as("nell'accento").isEqualTo("var(--accent-text)");
        List<Cascade.El> send = with(row, "button.meal-send");
        assertThat(value(css.winner(send, "background", PHONE))).isEqualTo("none");
        assertThat(value(css.winner(send, "color", PHONE))).as("la freccia nel dettaglio").isEqualTo("var(--accent-2-text)");
        assertThat(value(css.winner(with(row, "span.meal-field"), "background", PHONE))).as("il campo non ha un fondo suo")
                .isEqualTo("none");
    }

    @Test
    @DisplayName("«Come sto andando?», «Dettagli alimentazione» e «Registra un pasto passato» sono scuri come il box")
    void theCommandsAreDarkToo() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> ask = food("galassia", "div.nutrition-actions", "div.nutrition-ask");
        assertThat(value(css.winner(ask, "background", PHONE))).as("«Come sto andando?»").isEqualTo("var(--dark-box)");
        assertThat(value(css.winner(ask, "border", PHONE))).as("con il filo del dettaglio")
                .isEqualTo("1px solid color-mix(in srgb, var(--accent-2) 70%, transparent)");
        assertThat(value(css.winner(ask, "--ink", PHONE))).as("la scritta chiara: non è più un pieno").isEqualTo("inherit");
        assertThat(value(css.winner(food("galassia", "div.nutrition-actions", "details.nutrition-fold"), "background", PHONE)))
                .as("«Dettagli alimentazione»").isEqualTo("var(--dark-box)");
        assertThat(value(css.winner(food("galassia", "div.meal-past.is-bar"), "background", PHONE)))
                .as("«Registra un pasto passato»").isEqualTo("var(--dark-box)");
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String child) {
        List<Cascade.El> longer = new ArrayList<>(chain);
        longer.add(Cascade.El.of(child));
        return longer;
    }
}
