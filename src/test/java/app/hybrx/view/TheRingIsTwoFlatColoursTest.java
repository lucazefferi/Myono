package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'anello della condizione ha due colori pieni: il solco nel dettaglio, l'arco nell'accento.
 *
 * <p>Luca, 28/10: <i>«Anello condizione solo colori accento e dettaglio, nessun gradiente, elimina tutti gli
 * effetti glow dall'app»</i>. Fino al 28/10 l'arco correva dall'accento al dettaglio per quattro fermate in oklch,
 * con un secondo {@code <svg>} che ne portava l'alone e un terzo arco che pulsava di luce. Chiesto alla cascata, sul
 * cerchio vero dell'anello: un gradiente torna come {@code url(#...)} sul tratto, ed e' quello che questa vede.
 */
class TheRingIsTwoFlatColoursTest {

    private static final Path HERO = Path.of("src/main/resources/templates/fragments/readiness-hero.html");

    private static List<Cascade.El> circle(String cls) {
        return Cascade.chain("html", "body", "main.app-shell", "section.card", "div.readiness",
                "div.readiness-left.bento-tile", "div.gauge.gauge-hero", "svg", "g.gauge-ring", "circle." + cls);
    }

    @Test
    @DisplayName("l'arco e' l'accento pieno e il solco e' il dettaglio, senza filtro")
    void twoColoursNoFilter() throws IOException {
        Cascade css = Cascade.app();
        assertThat(css.winner(circle("gauge-arc"), "stroke", Cascade.Context.PHONE).value()).isEqualTo("var(--accent)");
        assertThat(css.winner(circle("gauge-track"), "stroke", Cascade.Context.PHONE).value())
                .startsWith("color-mix(in srgb, var(--accent-2)");
        assertThat(css.winner(circle("gauge-arc"), "filter", Cascade.Context.PHONE))
                .as("un filtro sull'arco che si disegna e' anche un alone, e una sfocatura per fotogramma").isNull();
    }

    @Test
    @DisplayName("nel frammento non ci sono piu' il gradiente, l'alone e l'arco che pulsava")
    void noGradientNoHalo() throws IOException {
        String page = Files.readString(HERO, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        // Solo l'anello: piu' giu' l'anello delle calorie ha le sue sfumature, che sono un'altra cosa.
        String hero = page.substring(page.indexOf("class=\"gauge gauge-hero\""), page.indexOf("class=\"gauge-inner\""));
        assertThat(hero).doesNotContain("<linearGradient").doesNotContain("url(#")
                .doesNotContain("gauge-pulse").doesNotContain("gauge-glow");
        assertThat(hero.split("stroke-dashoffset=\\$\\{summary.readinessDashOffset\\(389.6\\)\\}", -1).length - 1)
                .as("un arco solo, con lo scostamento scritto dal server").isEqualTo(1);
    }
}
