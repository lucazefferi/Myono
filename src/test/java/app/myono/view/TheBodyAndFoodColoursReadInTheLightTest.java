package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I segni del corpo e del cibo si leggono con ogni tavolozza (taglio 6, D8, 26/09: trovato nel tema chiaro, che è
 * uscito il 03/10; le regole restano, perché l'accento da leggere vale anche per le tavolozze scure).
 *
 * <p><b>Prima</b>, misurato con {@code getComputedStyle} a 360 nel chiaro: la linea e i punti del peso
 * in {@code --accent} (volt {@code rgb(215,255,46)}, tiffany {@code rgb(46,230,223)} sul bianco); le
 * sagome delle discipline e degli obiettivi in {@code --accent-2} nudo (con volt {@code rgb(242,244,247)},
 * bianco su bianco, anche nell'iscrizione, che usa le stesse classi); il filo del messaggio di Davide
 * su {@code /diet} in {@code --tiffany} scritto a mano, con qualunque tavolozza; e l'icona della carta
 * «Chi scrive un piano» in {@code --accent-3} ({@code ico-intake}), che con volt è quasi bianco.
 *
 * <p><b>Ora</b> il gemello da leggere di ogni colore: {@code --accent-text} per la linea, i punti, il
 * filo, l'icona <b>e le sagome</b>. Le sagome erano passate a {@code --accent-2-text} con il taglio (il
 * secondo colore del marchio «vuol dire allenamento»), contro la richiesta scritta di Luca: <i>«Le icone
 * delle discipline devono avere il colore dell'accento ovunque, tranne nel calendario mensile»</i>
 * (verifica delle regole, M5, 26/09). <b>E la linea dell'obiettivo è tratteggiata</b>: con la tavolozza
 * verde nel chiaro l'accento da leggere è {@code #168044} e la linea dell'obiettivo {@code --ok} è
 * {@code #1a7f37}, e il colore era l'unica cosa che le distingueva (E7).
 *
 * <p><b>E i colori del cibo che il taglio ha messo in vista</b> (verifica del browser, 26/09): la barra e il
 * quadratino «Calorie» in {@code --accent} nudo, volt puro sul bianco; le cifre delle proteine e dei grassi
 * nel foglio «I 7 giorni», ciano e giallo su un foglio bianco, 1,5 a 1. La barra nell'accento da leggere, le
 * cifre scurite nel chiaro con {@code --macro-shade} (a metà con il nero, come {@code --accent-2-text}),
 * nel buio i colori di sempre.
 *
 * <p>Chiesto alla cascata, per l'elemento vero con i suoi antenati ({@link Cascade}): una regola
 * scritta dopo con un altro selettore che rimettesse l'accento nudo la vincerebbe, e una prova che cerca
 * la regola giusta resterebbe verde. La catena del grafico è quella vera, {@code section.card.weight-trend}
 * (verifica delle prove, V15): una regola che nomina l'antenato vero la vincerebbe solo lì.
 */
class TheBodyAndFoodColoursReadInTheLightTest {

    private static final List<Cascade.El> CHART = Cascade.chain("html", "body", "main.app-shell",
            "section.card.weight-trend", "svg.weight-chart.is-visible");

    @Test
    @DisplayName("la linea e i punti del peso nell'accento da leggere")
    void theWeightLineReads() throws IOException {
        Cascade css = Cascade.app();
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(css.winner(with(CHART, "path.weight-line"), "stroke", where).value())
                    .isEqualTo("var(--accent-text)");
            assertThat(css.winner(with(CHART, "circle.weight-dot"), "fill", where).value())
                    .isEqualTo("var(--accent-text)");
        }
    }

    @Test
    @DisplayName("la linea dell'obiettivo verde e tratteggiata: non si distingue solo per colore")
    void theTargetLineIsDashed() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> target = with(CHART, "line.weight-target-line");
        assertThat(css.winner(target, "stroke", Cascade.Context.PHONE).value()).isEqualTo("var(--ok)");
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            String dashes = css.winner(target, "stroke-dasharray", where).value();
            assertThat(gapsAlongTheLine(dashes))
                    .as("«%s»: un tratteggio si guarda, non si conta - dei vuoti lungo i 100 della linea"
                            + " (pathLength), non un trattino che la copre tutta (100 0 100)", dashes)
                    .isGreaterThanOrEqualTo(10);
        }
    }

    /** La guardia prova anche se stessa: la linea piena di prima e quella con tre numeri non sono tratteggi. */
    @Test
    @DisplayName("il conto dei vuoti rifiuta le linee piene che si scrivono con più numeri")
    void theDashCountSeesAFullLine() {
        assertThat(gapsAlongTheLine("100")).isZero();
        assertThat(gapsAlongTheLine("100 0 100")).isZero();
        assertThat(gapsAlongTheLine("2 2 2 2")).isEqualTo(25);
    }

    /**
     * I vuoti (lunghezza sopra zero) che cominciano dentro alla linea, lunga 100 ({@code pathLength}): il
     * tratteggio si ripete, e una lista dispari si raddoppia, come fa il browser.
     */
    static int gapsAlongTheLine(String dasharray) {
        List<Double> dashes = java.util.Arrays.stream(dasharray.trim().split("[\\s,]+")).map(Double::parseDouble).toList();
        if (dashes.size() % 2 == 1) {
            List<Double> twice = new java.util.ArrayList<>(dashes);
            twice.addAll(dashes);
            dashes = twice;
        }
        if (dashes.stream().mapToDouble(Double::doubleValue).sum() <= 0) {
            return 0;
        }
        int gaps = 0;
        double at = 0;
        for (int i = 0; at < 100; i = (i + 1) % dashes.size()) {
            if (i % 2 == 1 && dashes.get(i) > 0) {
                gaps++;
            }
            at += dashes.get(i);
        }
        return gaps;
    }

    @Test
    @DisplayName("le sagome delle discipline e degli obiettivi nell'accento da leggere, qui e nell'iscrizione")
    void theDisciplineShapesRead() throws IOException {
        Cascade css = Cascade.app();
        for (String pick : List.of("label.discipline-pick", "label.goal-pick")) {
            for (String icon : List.of("svg.ico", "svg.ico.ico-training", "svg.ico.ico-intake")) {
                // La catena corta, e quella vera di /goals: una regola scritta dopo con un antenato in più
                // (la piega «Cosa alleni?») vincerebbe solo lì.
                for (List<Cascade.El> shape : List.of(
                        Cascade.chain("html", "body", "main.app-shell", "li.discipline", pick, icon),
                        Cascade.chain("html", "body", "main.app-shell", "form#goals-form",
                                "details#disciplines.card.card-fold.discipline-card[open]", "ul.discipline-list",
                                "li.discipline", pick, icon))) {
                    assertThat(css.winner(shape, "--ico-tint", Cascade.Context.PHONE).value())
                            .as(pick + " " + icon).isEqualTo("var(--accent-text)");
                    assertThat(css.winner(shape, "color", Cascade.Context.PHONE).value())
                            .as(pick + " " + icon).startsWith("var(--ico-tint");
                }
            }
        }
    }

    @Test
    @DisplayName("il filo del messaggio di Davide e l'icona della sua carta nell'accento da leggere")
    void theNutritionistCardReads() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> card = Cascade.chain("html", "body", "main.app-shell", "section.card.diet-professional");
        assertThat(css.winner(with(card, "p.diet-disclaimer"), "border-left", Cascade.Context.PHONE).value())
                .contains("var(--accent-text)").doesNotContain("tiffany");
        List<Cascade.El> icon = with(with(with(card, "div.card-head"), "div.card-title-row"), "svg.ico.ico-intake");
        assertThat(css.winner(icon, "--ico-tint", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
    }

    @Test
    @DisplayName("l'icona delle calorie nell'accento da leggere, e le cifre dei sette giorni nel loro colore")
    void theFoodColoursRead() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> kcal = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "section.nutrition-today", "div.nutrition-head", "span.macro-kcal.nutrition-kcal-ico");
        assertThat(css.winner(kcal, "--macro", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
        List<Cascade.El> week = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "dialog#settimana.checkin-dialog[id][open]", "div.checkin-form", "div.record-sheet-body",
                "ul.nutrition-history-list", "li.nutrition-history-row", "span.nutrition-history-figures");
        for (String macro : List.of("span.macro-carbs", "span.macro-protein", "span.macro-fat")) {
            assertThat(css.winner(with(week, macro), "color", Cascade.Context.PHONE).value()).as(macro)
                    .isEqualTo("color-mix(in srgb, var(--macro), black var(--macro-shade))");
        }
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        java.util.regex.Matcher shade = java.util.regex.Pattern.compile("--macro-shade:\\s*(\\d+)%").matcher(sheet);
        List<Integer> values = new java.util.ArrayList<>();
        while (shade.find()) {
            values.add(Integer.parseInt(shade.group(1)));
        }
        assertThat(values).as("il colore di sempre: la metà con il nero era del tema chiaro")
                .containsExactly(0);
    }

    /**
     * Le icone nuove del taglio, sulle loro catene vere: il segno di un pasto (la matita o la macchina
     * fotografica) e la freccia della pastiglia del peso. Le prendeva solo una guardia generale a scansione, o
     * niente (verifica delle prove, V16 e V16b).
     */
    @Test
    @DisplayName("il segno di un pasto e la freccia del peso nell'accento da leggere")
    void theNewIconsRead() throws IOException {
        Cascade css = Cascade.app();
        for (String icon : List.of("svg.ico", "svg.ico.ico-intake", "svg.ico.ico-training")) {
            List<Cascade.El> meal = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                    "section.nutrition-today", "div#pasti.nutrition-meals", "div.meal-card", "ul.record-list.meal-list",
                    "li.record-tile.meal-row", "a.record-open", "span.record-ico", icon);
            assertThat(css.winner(meal, "--ico-tint", Cascade.Context.PHONE).value()).as("pasto " + icon)
                    .isEqualTo("var(--accent-text)");
            assertThat(css.winner(meal, "color", Cascade.Context.PHONE).value()).as("pasto " + icon)
                    .startsWith("var(--ico-tint");
        }
        List<Cascade.El> pill = Cascade.chain("html", "body", "main.app-shell", "section.card.weight-today",
                "ul.weight-changes", "li.weight-change", "svg.ico");
        assertThat(css.winner(pill, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
        assertThat(css.winner(with(Cascade.chain("html", "body", "main.app-shell", "section.card.weight-today",
                "ul.weight-changes", "li.weight-change"), "b"), "color", Cascade.Context.PHONE).value())
                .isEqualTo("var(--accent-text)");
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }
}
