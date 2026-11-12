package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'arco dell'anello della condizione sfuma dall'accento al dettaglio, e nient'altro in mezzo.
 *
 * <p>Luca, 28/10: <i>«Anello condizione solo colori accento e dettaglio, nessun gradiente»</i>; letto come due colori pieni
 * (l'arco nell'accento, il solco nel dettaglio), e il 29/10 la correzione: <i>«ho detto ciò due colori sfumati senza
 * gradienti diversi non solo un colore»</i>. Quindi una sfumatura sola, con due fermate: l'accento e il dettaglio. Fino al
 * 28/10 le fermate erano quattro, mescolate in oklch con il croma alzato, e in mezzo passava un viola che non era nessuno dei
 * due colori. Niente alone, niente filtro sull'arco che si disegna ({@link NoGlowTest}).
 */
class TheRingRunsFromAccentToDetailTest {

    private static final Path HERO = Path.of("src/main/resources/templates/fragments/readiness-hero.html");

    private static List<Cascade.El> inRing(String... tail) {
        List<String> chain = new java.util.ArrayList<>(List.of("html", "body", "main.app-shell", "section.card",
                "div.readiness", "div.readiness-left.bento-tile", "div.gauge.gauge-hero", "svg"));
        chain.addAll(List.of(tail));
        return Cascade.chain(chain.toArray(String[]::new));
    }

    /** Solo l'anello: piu' giu' l'anello delle calorie ha le sue sfumature, che sono un'altra cosa. */
    private static String ring() throws IOException {
        String page = Files.readString(HERO, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        return page.substring(page.indexOf("class=\"gauge gauge-hero\""), page.indexOf("class=\"gauge-inner\""));
    }

    @Test
    @DisplayName("una sfumatura con due fermate, l'accento e il dettaglio")
    void twoStops() throws IOException {
        String ring = ring();
        Matcher gradient = Pattern.compile("(?s)<linearGradient id=\"gaugeRun\".*?</linearGradient>").matcher(ring);
        assertThat(gradient.find()).as("la sfumatura dell'arco").isTrue();
        Matcher stops = Pattern.compile("<stop class=\"([a-z-]+)\"").matcher(gradient.group());
        List<String> classes = new java.util.ArrayList<>();
        while (stops.find()) {
            classes.add(stops.group(1));
        }
        assertThat(classes).as("due fermate e non quattro: in mezzo nessun altro colore")
                .containsExactly("gauge-stop-accent", "gauge-stop-detail");

        Cascade css = Cascade.app();
        assertThat(css.winner(inRing("defs", "linearGradient", "stop.gauge-stop-accent"), "stop-color",
                Cascade.Context.PHONE).value()).isEqualTo("var(--accent)");
        assertThat(css.winner(inRing("defs", "linearGradient", "stop.gauge-stop-detail"), "stop-color",
                Cascade.Context.PHONE).value()).isEqualTo("var(--accent-2)");
    }

    @Test
    @DisplayName("l'arco porta la sfumatura e nessun filtro; un arco solo, con lo scostamento del server")
    void theArcWearsIt() throws IOException {
        Cascade css = Cascade.app();
        assertThat(css.winner(inRing("g.gauge-ring", "circle.gauge-arc"), "stroke", Cascade.Context.PHONE).value())
                .isEqualTo("url(#gaugeRun)");
        assertThat(css.winner(inRing("g.gauge-ring", "circle.gauge-arc"), "filter", Cascade.Context.PHONE))
                .as("un filtro sull'arco che si disegna e' un alone, e una sfocatura per fotogramma").isNull();

        String ring = ring();
        assertThat(ring).doesNotContain("gauge-pulse").doesNotContain("gauge-glow");
        assertThat(ring.split("stroke-dashoffset=\\$\\{summary.readinessDashOffset\\(389.6\\)\\}", -1).length - 1)
                .as("un arco solo").isEqualTo(1);
    }
}
