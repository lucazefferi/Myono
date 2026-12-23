package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.ConditionToday;
import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DashboardSummary;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The line under the ring of the condition, and the two rings of the Home.
 *
 * <p>Since 23/12 the line is «CONDIZIONE: OTTIMA», the word in the colour of its band, fixed in every palette: a code that
 * changes with the accent is not a code. From 14/11 it was a sentence («Pronto a spingere») with a dot in front. The «?» sits in
 * the corner of the tile.
 *
 * <p>E in Galassia gli spessori dei due anelli si scambiano (<i>«Anello calorie è troppo spesso e condizione troppo poco,
 * inverti lo spessore [...] con alone»</i>): la condizione spessa, le calorie di «Bruciate» sottili con l'alone nei loro
 * colori.
 */
class TheConditionWordHasItsColourTest {

    private static final Cascade.Context PHONE = new Cascade.Context(390, true, false);

    /** Il tratto fra la Home e la carta della condizione, come lo scrive il markup. */
    private static List<String> card(String style) {
        return List.of("html[data-style=" + style + "]", "body", "main.app-shell", "section.card.home-section",
                "section.condition-card", "div.readiness");
    }

    private static List<Cascade.El> chain(String style, String... rest) {
        List<String> all = new ArrayList<>(card(style));
        all.addAll(List.of(rest));
        return Cascade.chain(all.toArray(String[]::new));
    }

    private static List<Cascade.El> word(String style, String band) {
        return chain(style, "div.readiness-left.bento-tile", "div.readiness-text", "p.gauge-state.is-" + band);
    }

    private static List<Cascade.El> burn(String style, String... rest) {
        List<String> all = new ArrayList<>(List.of("div.condition-numbers", "div.tiles",
                "div.tile.tile-wide.tile-photo.tile-burn.is-visible", "span.kcal-row", "svg.kcal-ring"));
        all.addAll(List.of(rest));
        return chain(style, all.toArray(String[]::new));
    }

    /**
     * Le fasce sono quelle che la Home sa dire: ogni parola sotto l'anello è una chiave {@code dashboard.readiness.<fascia>}
     * (il frammento la legge così). Una fascia nuova con la sua parola entra qui da sola, e senza il suo gettone la prova
     * va rossa invece di lasciare un puntino trasparente.
     */
    private static List<String> bands() throws IOException {
        Properties words = new Properties();
        words.load(new StringReader(Files.readString(Path.of("src/main/resources/messages_it.properties"),
                StandardCharsets.UTF_8)));
        List<String> bands = new ArrayList<>();
        for (String key : words.stringPropertyNames()) {
            if (key.matches("dashboard\\.readiness\\.[A-Za-z]+") && !key.equals("dashboard.readiness.label")) {
                bands.add(key.substring("dashboard.readiness.".length()));
            }
        }
        assertThat(bands).as("le sei di oggi ci sono").contains("ready", "good", "caution", "easeOff", "rest", "unknown");
        return bands;
    }

    private static String token(String band) {
        return "var(--condition-" + band.replaceAll("([A-Z])", "-$1").toLowerCase() + ")";
    }

    @Test
    @DisplayName("la parola porta la sua fascia, scritta dal server")
    void theWordCarriesItsBand() {
        DashboardSummary summary = new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none());
        Map<String, Object> model = new HashMap<>();
        model.put("summary", summary);
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        String hero = TemplatePages.view("fragments/readiness-hero :: hero", model);

        assertThat(hero.replaceAll(">\\s+<", "><")).contains("<p class=\"gauge-state is-ready\"><span>Condizione:</span><b>Ottima</b></p>");
    }

    /** «La condizione da ora in poi sarà scritta CONDIZIONE: e le fasce con colore corrispondente» (Luca, 23/12). */
    @Test
    @DisplayName("«CONDIZIONE:» e la fascia nel suo colore: verde, blu, giallo, arancio, rosso man mano che scende, nei due stili")
    void eachBandHasItsColour() throws IOException {
        Cascade css = Cascade.app();
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        for (String style : List.of("galassia", "bento")) {
            for (String band : bands()) {
                List<Cascade.El> line = word(style, band);
                List<Cascade.El> word = new ArrayList<>(line);
                word.add(Cascade.El.of("b"));
                assertThat(css.winner(word, "color", PHONE).value()).as("la parola di %s in %s", band, style).isEqualTo("var(--band)");
                assertThat(css.winner(line, "--band", PHONE).value()).as("il colore di %s in %s", band, style).isEqualTo(token(band));
                assertThat(css.winner(line, "text-transform", PHONE).value()).as("in maiuscolo, in %s", style).isEqualTo("uppercase");
                assertThat(css.winner(line, "white-space", PHONE).value()).as("su una riga, in %s", style).isEqualTo("nowrap");
            }
        }
        for (String band : bands()) {
            String name = token(band).substring(4, token(band).length() - 1);
            assertThat(sheet).as("il gettone di %s, dichiarato una volta in :root", band).contains("  " + name + ": ");
        }
    }

    /** The line is as wide as the ring beside the silhouette: a word of two, or a long one, would not fit on a small phone. */
    @Test
    @DisplayName("una fascia è una parola sola e corta, in tutte e due le lingue")
    void aBandIsOneShortWord() throws IOException {
        for (String file : List.of("messages_it.properties", "messages.properties")) {
            Properties words = new Properties();
            words.load(new StringReader(Files.readString(Path.of("src/main/resources", file), StandardCharsets.UTF_8)));
            for (String band : bands()) {
                assertThat(words.getProperty("dashboard.readiness." + band)).as(file + ", " + band).matches("\\S{1,9}");
            }
        }
    }

    @Test
    @DisplayName("il «?» è il summary, nell'angolo in alto a destra della tessera, 44 per 44")
    void theQuestionMarkSitsInTheCorner() throws IOException {
        Cascade css = Cascade.app();
        // Il summary intero nell'angolo, non il solo segno: con il segno spostato e il summary rimasto sotto la parola il
        // dito vero di Chromium mandava il click alla tessera, e il fumetto non si apriva (14/11, col tocco via CDP).
        List<Cascade.El> summary = chain("bento", "div.readiness-left.bento-tile", "div.readiness-text",
                "details.explain.readiness-state", "summary");
        assertThat(css.winner(summary, "position", PHONE).value()).isEqualTo("absolute");
        assertThat(css.winner(summary, "top", PHONE).value()).isEqualTo("0");
        // In Bento the top left corner since 15/12 night: on the right the day sits in the card, and the «?» covered it.
        assertThat(css.winner(summary, "left", PHONE).value()).isEqualTo("0");
        assertThat(css.winner(summary, "right", PHONE).value()).isEqualTo("auto");
        assertThat(css.winner(summary, "width", PHONE).value()).isEqualTo("44px");
        assertThat(css.winner(summary, "height", PHONE).value()).isEqualTo("44px");
        List<Cascade.El> mark = new ArrayList<>(summary);
        mark.add(Cascade.El.of("span.explain-mark"));
        Cascade.Winner markPosition = css.winner(mark, "position", PHONE);
        assertThat(markPosition == null || markPosition.value().equals("static"))
                .as("il segno sta nel summary, non fuori").isTrue();
        List<Cascade.El> tile = chain("bento", "div.readiness-left.bento-tile");
        assertThat(css.winner(tile, "position", PHONE).value()).as("l'angolo è quello della tessera").isEqualTo("relative");
    }

    @Test
    @DisplayName("in Galassia la condizione è spessa e le calorie sottili, senza alone, anche nel nuovo Bento")
    void theRingsSwapInGalassia() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> basal = burn("galassia", "g.kcal-ring-arcs", "circle.kcal-ring-basal");
        assertThat(css.winner(basal, "stroke-width", PHONE).value()).isEqualTo("1.15");
        assertThat(css.winner(burn("galassia", "mask", "circle.kcal-reveal"), "stroke-width", PHONE).value())
                .as("la maschera resta larga quanto l'anello").isEqualTo("8");
        for (String style : List.of("galassia", "bento")) {
            Cascade.Winner filter = css.winner(burn(style, "g.kcal-ring-arcs"), "filter", PHONE);
            assertThat(filter == null || filter.value().equals("none"))
                    .as("Luca, 15/12: niente neon sull'anello delle calorie, in %s", style).isTrue();
        }
        assertThat(css.winner(burn("bento", "g.kcal-ring-arcs", "circle.kcal-ring-basal"),
                "stroke-width", PHONE).value()).as("the new Bento is Galassia here").isEqualTo("1.15");

        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> track = chain(style, "div.readiness-left.bento-tile", "div.gauge.gauge-hero", "svg",
                    "g.gauge-ring", "circle.gauge-track");
            assertThat(css.winner(track, "stroke-width", PHONE).value()).as("il solco in %s", style)
                    .isEqualTo("8.5");
        }

        String hero = Files.readString(Path.of("src/main/resources/templates/fragments/readiness-hero.html"),
                StandardCharsets.UTF_8);
        assertThat(hero).as("l'anello delle calorie non ha più il filtro dell'alone").doesNotContain("<filter");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).as("la tela dell'anello acceso ha il filo spesso come l'arco").contains("var FILO = 8.5;");
    }
}
