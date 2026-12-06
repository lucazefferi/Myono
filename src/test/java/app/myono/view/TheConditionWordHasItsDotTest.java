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
 * La parola sotto l'anello della condizione e i due anelli della Home (14/11).
 *
 * <p>Luca, sulla Home di Davide: <i>«"PRONTO A Spingere" scritto così è brutto trova uno stile più bello e adatto alla
 * home (sia tema galassia che bento, anche uguali)»</i>, e scelto il mock A: la frase normale, in minuscolo, con un
 * puntino davanti; poi <i>«Pallino della condizione varia da verde blu giallo arancio rosso per valore a decrescere»</i>.
 * Il puntino ha un colore fisso per fascia, uguale in ogni tavolozza, come l'angolo delle carte: un codice che cambia con
 * l'accento non è un codice. Il «?» va nell'angolo in alto a destra, come nelle tessere accanto.
 *
 * <p>E in Galassia gli spessori dei due anelli si scambiano (<i>«Anello calorie è troppo spesso e condizione troppo poco,
 * inverti lo spessore [...] con alone»</i>): la condizione spessa, le calorie di «Bruciate» sottili con l'alone nei loro
 * colori.
 */
class TheConditionWordHasItsDotTest {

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

        assertThat(hero).contains("<p class=\"gauge-state is-" + summary.readinessLabel() + "\">");
    }

    @Test
    @DisplayName("un puntino per fascia: verde, blu, giallo, arancio, rosso man mano che scende, in tutti e due gli stili")
    void eachBandHasItsColour() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            for (String band : bands()) {
                Cascade.Winner dot = css.winner(word(style, band), "background", PHONE, "::before");
                assertThat(dot).as("il puntino di %s in %s", band, style).isNotNull();
                assertThat(dot.value()).as("il puntino di %s in %s (vince «%s»)", band, style, dot.selector())
                        .isEqualTo(token(band));
            }
            Cascade.Winner face = css.winner(word(style, "ready"), "text-transform", PHONE);
            assertThat(face.value()).as("la frase normale, non maiuscola, in %s", style).isEqualTo("none");
        }
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        for (String band : bands()) {
            String name = token(band).substring(4, token(band).length() - 1);
            assertThat(sheet).as("il gettone di %s, dichiarato una volta in :root", band).contains("  " + name + ": ");
        }
        assertThat(css.winner(word("galassia", "ready"), "box-shadow", PHONE, "::before").value())
                .as("in Galassia il puntino si accende nel colore della sua fascia").contains("var(--dot)");
        for (String band : bands()) {
            assertThat(css.winner(word("galassia", band), "--dot", PHONE).value()).as("l'alone di %s", band)
                    .isEqualTo(token(band));
        }
        Cascade.Winner bento = css.winner(word("bento", "ready"), "box-shadow", PHONE, "::before");
        assertThat(bento == null || bento.value().equals("none")).as("in Bento niente alone").isTrue();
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
        assertThat(css.winner(summary, "right", PHONE).value()).isEqualTo("0");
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
    @DisplayName("in Galassia la condizione è spessa e le calorie sottili con l'alone; in Bento restano com'erano")
    void theRingsSwapInGalassia() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> basal = burn("galassia", "g.kcal-ring-glow", "g.kcal-ring-arcs", "circle.kcal-ring-basal");
        assertThat(css.winner(basal, "stroke-width", PHONE).value()).isEqualTo("1.15");
        assertThat(css.winner(burn("galassia", "mask", "circle.kcal-reveal"), "stroke-width", PHONE).value())
                .as("la maschera resta larga, o non scoprirebbe l'alone").isEqualTo("8");
        assertThat(css.winner(burn("galassia", "g.kcal-ring-glow"), "filter", PHONE).value()).isEqualTo("url(#kcalAlone)");
        Cascade.Winner arcsFilter = css.winner(burn("galassia", "g.kcal-ring-glow", "g.kcal-ring-arcs"), "filter", PHONE);
        assertThat(arcsFilter == null || arcsFilter.value().equals("none"))
                .as("non sul gruppo con la maschera, che taglierebbe l'alone").isTrue();
        assertThat(css.winner(burn("bento", "g.kcal-ring-glow", "g.kcal-ring-arcs", "circle.kcal-ring-basal"),
                "stroke-width", PHONE).value()).isEqualTo("2.3");
        Cascade.Winner bentoFilter = css.winner(burn("bento", "g.kcal-ring-glow"), "filter", PHONE);
        assertThat(bentoFilter == null || bentoFilter.value().equals("none")).as("in Bento niente alone").isTrue();

        List<Cascade.El> relit = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell",
                "section.card.home-section", "section.condition-card", "div.readiness", "div.condition-numbers",
                "div.tiles", "div.tile.tile-wide.tile-photo.tile-burn.is-visible.is-relit", "span.kcal-row",
                "svg.kcal-ring", "g.kcal-ring-glow");
        assertThat(css.winner(relit, "animation", new Cascade.Context(390, true, false)).value())
                .as("passando a Galassia dal selettore l'alone si accende subito").isEqualTo("none");

        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> track = chain(style, "div.readiness-left.bento-tile", "div.gauge.gauge-hero", "svg",
                    "g.gauge-ring", "circle.gauge-track");
            assertThat(css.winner(track, "stroke-width", PHONE).value()).as("il solco in %s", style)
                    .isEqualTo(style.equals("galassia") ? "8.5" : "9");
        }

        String hero = Files.readString(Path.of("src/main/resources/templates/fragments/readiness-hero.html"),
                StandardCharsets.UTF_8);
        assertThat(hero).as("il filtro dell'alone sta nel frammento").contains("<filter id=\"kcalAlone\"");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).as("la tela dell'anello acceso ha il filo spesso come l'arco").contains("var FILO = 8.5;");
    }

    /**
     * Luca, 06/12, con la Home cerchiata: <i>«Anello della condizione più grande. Dai meno margine superiore e inferiore alla
     * scritta buona condizione, così facciamo spazio per l'anello più grande»</i>. La parola non tiene più l'altezza del
     * summary di prima (44 punti, con 8 sopra e 4 di margine): l'anello prende quei trenta punti.
     */
    @Test
    @DisplayName("l'anello più grande, e la parola sotto senza l'aria di prima, in tutti e due gli stili")
    void aBiggerRingAndATighterWord() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> word = word(style, "good");
            assertThat(Cascade.px(css.winner(word, "margin-top", PHONE))).as("sopra la parola, in %s", style).isZero();
            assertThat(Cascade.px(css.winner(word, "padding-top", PHONE))).as("sopra la parola, in %s", style).isZero();
            Cascade.Winner tall = css.winner(word, "min-height", PHONE);
            assertThat(tall == null || "0".equals(tall.value()) || "auto".equals(tall.value()))
                    .as("la parola alta quanto la sua riga, in %s (vince «%s»)", style, tall == null ? "-" : tall.value()).isTrue();
            String ring = css.winner(chain(style, "div.readiness-left.bento-tile", "div.gauge.gauge-hero"), "width", PHONE).value();
            assertThat(ring).as("l'anello di %s", style).isIn("min(150px, 38vw)", "min(146px, 37vw)");
        }
    }
}
