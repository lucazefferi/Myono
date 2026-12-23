package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The light under the dots, in the ring of the condition and in the «+» of Vetro. Luca, 23/12, on the three lights moved by the
 * stylesheet: <i>«ha una riga dritta tra i colori, deve essere curvilinea che cambia durante il movimento»</i> and <i>«qua ci sono
 * dei tagli netti»</i>.
 */
class TheLightUnderTheDotsTest {

    private static final Path RESOURCES = Path.of("src/main/resources");

    private static String read(String file) throws IOException {
        return Files.readString(RESOURCES.resolve(file), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("la luce è una tela sola, nell'anello e nel «+», e la pagina carica chi la disegna")
    void oneCanvas() throws IOException {
        String field = TemplatePages.view("fragments/dot-field :: field", java.util.Map.of());
        assertThat(field).contains("<canvas class=\"dot-light\"").contains("only-vetro").contains("aria-hidden=\"true\"").doesNotContain("<i");
        assertThat(read("templates/layout.html")).contains("@{/js/dot-field.js}").contains("~{fragments/dot-field :: field}");
        assertThat(read("templates/fragments/vetro-hero.html")).contains("~{fragments/dot-field :: field}");
    }

    @Test
    @DisplayName("niente bande dritte né forme tagliate che si spostano sotto i puntini")
    void noStraightBand() throws IOException {
        List<String> rules = read("static/css/app.css").replaceAll("(?s)/\\*.*?\\*/", "").lines()
                .filter(line -> line.contains("dot-light")).toList();
        assertThat(rules).isNotEmpty().noneMatch(line -> line.contains("gradient") || line.contains("animation") || line.contains("@keyframes"));
    }

    @Test
    @DisplayName("nel «+» i puntini sono del solo accento, e pieni; nell'anello fra accento e dettaglio")
    void thePlusIsOfTheAccentAlone() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> plus = Cascade.chain("html[data-style=galassia]", "body", "nav.bottom-bar", "label.mic-fab.actions-fab",
                "span.dot-field.only-vetro", "canvas.dot-light");
        assertThat(css.winner(plus, "border-color", Cascade.Context.PHONE).value()).isEqualTo("var(--accent)");
        assertThat(css.winner(plus, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--accent)");
        assertThat(css.winner(plus.subList(0, 5), "opacity", Cascade.Context.PHONE)).as("no veil on the dots of the «+»").isNull();
        List<Cascade.El> ring = Cascade.chain("html[data-style=galassia]", "body", "span.vetro-dial-field",
                "span.dot-field.only-vetro", "canvas.dot-light");
        assertThat(css.winner(ring, "border", Cascade.Context.PHONE).value()).contains("var(--accent-2)");
    }

    @Test
    @DisplayName("ferma con le animazioni ridotte, spenta quando non si vede e in Bento, mai più di trenta volte al secondo")
    void itCostsLittle() throws IOException {
        assertThat(read("static/js/dot-field.js")).contains("(prefers-reduced-motion: reduce)").contains("if (!still.matches) { requestAnimationFrame(step); }")
                .contains("IntersectionObserver").contains("if (state.seen) { draw(state, clock); }").contains("var EVERY = 33;")
                .contains("root.dataset.style === 'galassia'");
    }
}
