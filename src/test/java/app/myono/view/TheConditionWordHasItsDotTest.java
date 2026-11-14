package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.ConditionToday;
import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DashboardSummary;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * inverti lo spessore [...] con alone»</i>): la condizione spessa, le calorie sottili con l'alone nei loro colori.
 */
class TheConditionWordHasItsDotTest {

    private static final List<String> BANDS = List.of("ready", "good", "caution", "easeOff", "rest", "unknown");
    private static final Cascade.Context PHONE = new Cascade.Context(390, true, false);

    private static List<Cascade.El> word(String style, String band) {
        return Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell", "section.condition-card",
                "div.readiness", "div.readiness-left.bento-tile", "div.readiness-text", "details.explain.readiness-state",
                "summary", "span.gauge-state.is-" + band);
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

        assertThat(hero).contains("<span class=\"gauge-state is-" + summary.readinessLabel() + "\">");
    }

    @Test
    @DisplayName("un puntino per fascia: verde, blu, giallo, arancio, rosso man mano che scende, in tutti e due gli stili")
    void eachBandHasItsColour() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            for (String band : BANDS) {
                Cascade.Winner dot = css.winner(word(style, band), "background", PHONE, "::before");
                assertThat(dot).as("il puntino di %s in %s", band, style).isNotNull();
                assertThat(dot.value()).as("il puntino di %s in %s (vince «%s»)", band, style, dot.selector())
                        .isEqualTo("var(--condition-" + band.replaceAll("([A-Z])", "-$1").toLowerCase() + ")");
            }
            Cascade.Winner face = css.winner(word(style, "ready"), "text-transform", PHONE);
            assertThat(face.value()).as("la frase normale, non maiuscola, in %s", style).isEqualTo("none");
        }
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(sheet).as("colori fissi, dichiarati una volta in :root").contains("--condition-ready: #")
                .contains("--condition-good: #").contains("--condition-caution: #").contains("--condition-ease-off: #")
                .contains("--condition-rest: #").contains("--condition-unknown: ");
        assertThat(css.winner(word("galassia", "ready"), "box-shadow", PHONE, "::before").value())
                .as("in Galassia il puntino si accende nel colore della sua fascia").contains("var(--dot)");
        for (String band : BANDS) {
            assertThat(css.winner(word("galassia", band), "--dot", PHONE).value()).as("l'alone di %s", band)
                    .isEqualTo("var(--condition-" + band.replaceAll("([A-Z])", "-$1").toLowerCase() + ")");
        }
        Cascade.Winner bento = css.winner(word("bento", "ready"), "box-shadow", PHONE, "::before");
        assertThat(bento == null || bento.value().equals("none")).as("in Bento niente alone").isTrue();
    }

    @Test
    @DisplayName("il «?» sta nell'angolo in alto a destra della tessera")
    void theQuestionMarkSitsInTheCorner() throws IOException {
        List<Cascade.El> mark = new ArrayList<>(word("bento", "ready"));
        mark.set(mark.size() - 1, Cascade.El.of("span.explain-mark"));
        assertThat(Cascade.app().winner(mark, "position", PHONE).value()).isEqualTo("absolute");
    }

    @Test
    @DisplayName("in Galassia la condizione è spessa e le calorie sottili con l'alone; in Bento restano com'erano")
    void theRingsSwapInGalassia() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> kcal = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell",
                "section.condition-card", "span.kcal-row", "svg.kcal-ring", "circle.kcal-ring-basal");
        assertThat(css.winner(kcal, "stroke-width", PHONE).value()).isEqualTo("1.15");
        List<Cascade.El> arcs = new ArrayList<>(kcal);
        arcs.set(arcs.size() - 1, Cascade.El.of("g.kcal-ring-arcs"));
        assertThat(css.winner(arcs, "filter", PHONE).value()).isEqualTo("url(#kcalAlone)");
        List<Cascade.El> bento = new ArrayList<>(kcal);
        bento.set(0, Cascade.El.of("html[data-style=bento]"));
        assertThat(css.winner(bento, "stroke-width", PHONE).value()).isEqualTo("2.3");
        List<Cascade.El> bentoArcs = new ArrayList<>(arcs);
        bentoArcs.set(0, Cascade.El.of("html[data-style=bento]"));
        Cascade.Winner bentoFilter = css.winner(bentoArcs, "filter", PHONE);
        assertThat(bentoFilter == null || bentoFilter.value().equals("none")).as("in Bento niente alone").isTrue();

        List<Cascade.El> arc = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell",
                "section.condition-card", "div.gauge.gauge-hero", "svg", "g.gauge-ring", "circle.gauge-arc");
        assertThat(css.winner(arc, "stroke-width", PHONE).value()).isEqualTo("9");

        String hero = Files.readString(Path.of("src/main/resources/templates/fragments/readiness-hero.html"),
                StandardCharsets.UTF_8);
        assertThat(hero).as("il filtro dell'alone sta nel frammento").contains("<filter id=\"kcalAlone\"");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).as("la tela dell'anello acceso ha il filo spesso come l'arco").contains("var FILO = 8.5;");
    }
}
