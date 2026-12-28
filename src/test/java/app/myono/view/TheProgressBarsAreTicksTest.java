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
 * Every progress bar is slanted ticks, grey on the track and in the palette's two colours as far as it is full: the calories
 * since 24/12 (Luca: «una serie di lineette verticali inclinate a dx di 20% colorate fin dove saturate e grigie per il rimanente
 * della barra»), the others since 28/12 (Davide: «Togli tutte le barre ondulate dall'app, queste falle a tacche come calorie»).
 * Asked of the cascade on the real chains, in both styles. The rings of the macros have no halo.
 */
class TheProgressBarsAreTicksTest {

    private static final List<String> STYLES = List.of("galassia", "bento");
    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path SHEETS = Path.of("src/main/resources/static/css");

    /** The tracks of the app, inside what holds them: the calories last, the only one eighteen points high. */
    private static final List<List<String>> TRACKS = List.of(
            List.of("dialog#condizione.checkin-dialog", "ul.condition-workouts", "li.condition-workout", "span.condition-workout-row",
                    "span.macro-track.condition-workout-bar"),
            List.of("section.next-workout", "div.week-cycle", "span.week-cycle-bar"),
            List.of("details.ai-left", "span.ai-left-meters", "span.ai-left-meter", "span.ai-left-track"),
            List.of("div.proposal-wait", "div.proposal-wait-progress", "span.ai-left-track"),
            List.of("section.admin-users", "span.admin-row-figures", "span.admin-period", "span.admin-period-bar", "span.ai-left-track"),
            List.of("section.nutrition-today", "div.nutrition-head", "div.nutrition-progress", "span.nutrition-progress-track"));

    private static List<Cascade.El> track(String style, List<String> inside) {
        List<String> whole = new ArrayList<>(List.of("html[data-style=" + style + "]", "body", "main.app-shell"));
        whole.addAll(inside);
        return Cascade.chain(whole.toArray(String[]::new));
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String child) {
        List<Cascade.El> longer = new ArrayList<>(chain);
        longer.add(Cascade.El.of(child));
        return longer;
    }

    private static String fillOf(List<String> inside) {
        return inside.get(inside.size() - 1).contains("ai-left-track") ? "span.ai-left-fill" : "span.macro-fill";
    }

    @Test
    @DisplayName("ogni barra di avanzamento è a tacche inclinate: grigie sulla pista, dal dettaglio all'accento fin dove è carica")
    void everyBarIsSlantedTicks() throws IOException {
        Cascade css = Cascade.app();
        for (String style : STYLES) {
            for (List<String> inside : TRACKS) {
                String bar = style + " " + inside.get(inside.size() - 1);
                List<Cascade.El> track = track(style, inside);
                assertThat(css.winner(track, "transform", Cascade.Context.PHONE).value()).as(bar + ": inclinate a destra")
                        .isEqualTo("skewX(-20deg)");
                assertThat(css.winner(track, "background", Cascade.Context.PHONE).value()).as(bar + ": la pista, tacche grigie")
                        .startsWith("repeating-linear-gradient(90deg, color-mix(in srgb, var(--ink) 20%, transparent) 0 3px, transparent 3px 8px");
                assertThat(css.winner(track, "height", Cascade.Context.PHONE).value()).as(bar + ": l'altezza")
                        .isEqualTo(inside.contains("div.nutrition-progress") ? "18px" : "14px");
                List<Cascade.El> fill = with(track, fillOf(inside) + ".fill-50");
                assertThat(css.winner(fill, "background", Cascade.Context.PHONE).value())
                        .as(bar + ": i due colori della tavolozza, misurati sulla pista intera")
                        .startsWith("linear-gradient(90deg, var(--bar-from, var(--accent-2)), var(--bar-to, var(--accent)))")
                        .contains("calc(100% * 100 / var(--f, 100))");
                assertThat(css.winner(fill, "mask", Cascade.Context.PHONE).value()).as(bar + ": le stesse tacche").isEqualTo("var(--ticks)");
                assertThat(css.winner(fill, "width", Cascade.Context.PHONE).value()).as(bar + ": si ferma su una tacca intera")
                        .isEqualTo("round(down, calc(var(--f, 100) * 1%), 8px)");
                for (String pseudo : List.of("::before", "::after")) {
                    assertThat(css.winner(fill, "content", Cascade.Context.PHONE, pseudo)).as(bar + ": niente disegnato sopra").isNull();
                }
                assertThat(css.winner(with(track, fillOf(inside) + ".fill-0"), "--f", Cascade.Context.PHONE).value())
                        .as(bar + ": a zero nessuna tacca colorata").isEqualTo("0");
                assertThat(css.winner(with(track, fillOf(inside) + ".fill-100"), "width", Cascade.Context.PHONE).value())
                        .as(bar + ": piena, fino all'ultima tacca").isEqualTo("100%");
            }
        }
    }

    @Test
    @DisplayName("la riserva del coach che finisce tiene il suo colore: gialla dal 70%, rossa dal 90%")
    void theReserveThatEndsKeepsItsColour() throws IOException {
        Cascade css = Cascade.app();
        for (var state : List.of(List.of("low", "var(--warn)"), List.of("spent", "var(--danger)"))) {
            List<Cascade.El> fill = with(track("galassia", TRACKS.get(2)), "span.ai-left-fill.ai-left-fill--" + state.get(0) + ".fill-90");
            for (String end : List.of("--bar-from", "--bar-to")) {
                assertThat(css.winner(fill, end, Cascade.Context.PHONE).value()).as(state.get(0) + " " + end).isEqualTo(state.get(1));
            }
        }
    }

    /** A bar with a box of its own would be flat, or a wave again: the fill of every template stands in one of the four tracks. */
    @Test
    @DisplayName("nessuna barra ondulata resta, e ogni barra dei template sta in una delle piste a tacche")
    void noWaveIsLeft() throws IOException {
        try (var sheets = Files.walk(SHEETS)) {
            for (Path sheet : sheets.filter(path -> path.toString().endsWith(".css")).toList()) {
                assertThat(Files.readString(sheet).replaceAll("(?s)/\\*.*?\\*/", "")).as(sheet.toString()).doesNotContain("--wave")
                        .doesNotContain("wave-fill").doesNotContain("wave-rail");
            }
        }
        var fill = java.util.regex.Pattern.compile("<(\\w+)([^<>]*)>\\s*<span[^<>]*class=\"(?:macro-fill|ai-left-fill)\\b");
        int found = 0;
        try (var pages = Files.walk(TEMPLATES)) {
            for (Path page : pages.filter(path -> path.toString().endsWith(".html")).toList()) {
                String html = Files.readString(page).replaceAll("(?s)<!--.*?-->", "");
                long fills = java.util.regex.Pattern.compile("class=\"(?:macro-fill|ai-left-fill)\\b").matcher(html).results().count();
                var parents = fill.matcher(html).results().map(one -> one.group(2)).toList();
                assertThat(parents).as(page + ": ogni barra ha la sua pista").hasSize((int) fills).allSatisfy(attributes ->
                        assertThat(attributes).containsPattern("\\b(nutrition-progress-track|macro-track|week-cycle-bar|ai-left-track)\\b"));
                found += parents.size();
            }
        }
        assertThat(found).as("le barre dei template").isGreaterThanOrEqualTo(6);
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
