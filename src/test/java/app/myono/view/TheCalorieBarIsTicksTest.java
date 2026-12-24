package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The calorie bar of the food box is slanted ticks, and the rings of the macros have no halo (Luca, 24/12: «Togli alone neon
 * ai cerchi macro, elimina la barra ondulata e la barra ora diventa una serie di lineette verticali inclinate a dx di 20%
 * colorate fin dove saturate e grigie per il rimanente della barra»). Asked of the cascade on the real chains, in both styles.
 */
class TheCalorieBarIsTicksTest {

    private static final List<String> STYLES = List.of("galassia", "bento");

    private static List<Cascade.El> track(String style) {
        return Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell", "section.nutrition-today",
                "div.nutrition-head", "div.nutrition-progress", "span.nutrition-progress-track");
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String child) {
        List<Cascade.El> longer = new ArrayList<>(chain);
        longer.add(Cascade.El.of(child));
        return longer;
    }

    @Test
    @DisplayName("la barra delle calorie è a lineette inclinate: grigie sulla pista, dal dettaglio all'accento fin dove è carica")
    void theBarIsSlantedTicks() throws IOException {
        Cascade css = Cascade.app();
        for (String style : STYLES) {
            List<Cascade.El> track = track(style);
            assertThat(css.winner(track, "transform", Cascade.Context.PHONE).value()).as(style + ": inclinate a destra")
                    .isEqualTo("skewX(-20deg)");
            assertThat(css.winner(track, "background", Cascade.Context.PHONE).value()).as(style + ": la pista, lineette grigie")
                    .startsWith("repeating-linear-gradient(90deg, color-mix(in srgb, var(--ink) 20%, transparent) 0 3px, transparent 3px 8px");
            List<Cascade.El> fill = with(track, "span.macro-fill.fill-50");
            assertThat(css.winner(fill, "background", Cascade.Context.PHONE).value())
                    .as(style + ": i due colori della tavolozza, misurati sulla pista intera")
                    .startsWith("linear-gradient(90deg, var(--accent-2), var(--accent))").contains("calc(100% * 100 / var(--f, 100))");
            assertThat(css.winner(fill, "mask", Cascade.Context.PHONE).value()).as(style + ": le stesse lineette").isEqualTo("var(--ticks)");
            assertThat(css.winner(fill, "content", Cascade.Context.PHONE, "::before").value()).as(style + ": niente onda")
                    .isEqualTo("none");
            assertThat(css.winner(fill, "content", Cascade.Context.PHONE, "::after").value()).as(style + ": niente pista dell'onda")
                    .isEqualTo("none");
            assertThat(css.winner(with(track, "span.macro-fill.fill-0"), "width", Cascade.Context.PHONE).value())
                    .as(style + ": a zero nessuna lineetta colorata").isEqualTo("0");
        }
    }

    /** The ticks are uncovered where they stand: a clip on the fill, never a width that grows and drags them along. */
    @Test
    @DisplayName("all'ingresso le lineette si scoprono da sinistra, ferme; con «riduci movimento» niente")
    void theTicksAreUncoveredNotStretched() throws IOException {
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(sheet)
                .containsPattern("prefers-reduced-motion: no-preference\\) \\{\\s*\\.nutrition-progress\\.is-visible \\.macro-fill \\{ animation: ticks-fill 2\\.5s ")
                .contains("@keyframes ticks-fill { from { clip-path: inset(0 100% 0 0); } to { clip-path: inset(0 0 0 0); } }");
    }

    @Test
    @DisplayName("gli anelli dei macro non hanno alone, nemmeno oltre l'obiettivo, e i numeri fuori scala restano arancioni")
    void theRingsHaveNoHalo() throws IOException {
        Cascade css = Cascade.app();
        for (String style : STYLES) {
            for (String ring : List.of("li.macro-ring.macro-carbs", "li.macro-ring.macro-fat.is-over")) {
                List<Cascade.El> dial = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                        "section.nutrition-today", "ul.macro-rings", ring, "span.macro-ring-dial");
                assertThat(css.winner(with(dial, "svg"), "filter", Cascade.Context.PHONE)).as(style + " " + ring + ": nessun alone")
                        .isNull();
                assertThat(css.winner(dial, "content", Cascade.Context.PHONE, "::before")).as(style + " " + ring + ": nessuna foschia")
                        .isNull();
            }
            List<Cascade.El> over = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                    "section.nutrition-today", "ul.macro-rings", "li.macro-ring.macro-fat.is-over", "span.macro-ring-dial",
                    "span.macro-ring-pct");
            assertThat(css.winner(over, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--over)");
        }
    }
}
