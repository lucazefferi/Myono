package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>«Alimentazione» in one view, with the box of the meal always above the bar or above the keyboard</b> (29/12).
 *
 * <p>Davide, with a video from an iPhone: <i>«Deve sempre aprire con box testo sopra tastiera, box di testo si allunga se aumentano
 * le righe fino a massimo 3 righe, la schermata completa deve stare in una inquadratura»</i>. The box was under the bar, then under
 * the keys, and the page jumped to reach it. Where the box stands while somebody writes is in
 * {@code mobile/tests/meal-box.test.mjs}; here what the page and the sheet promise to that script.
 */
class TheMealBoxIsAlwaysInViewTest {

    private static final Cascade.Context PHONE = Cascade.Context.PHONE;

    private static List<Cascade.El> chain(String style, String... rest) {
        List<String> specs = new java.util.ArrayList<>(List.of("html[data-style=" + style + "]", "body", "main.app-shell",
                "div#nutrition.nutrition-page[data-on-home]", "section.nutrition-today", "div.nutrition-frame"));
        specs.addAll(List.of(rest));
        return Cascade.chain(specs.toArray(String[]::new));
    }

    @Test
    @DisplayName("sulla home il titolo, le calorie, gli anelli, il pasto del piano e la casella stanno in un'inquadratura, in quest'ordine")
    void oneView() throws Exception {
        String home = new HomePages().render(Map.of());
        String view = TemplatePages.element(home, "<div class=\"nutrition-frame\"");
        List<Integer> order = List.of(view.indexOf("nutrition-details"), view.indexOf("class=\"nutrition-head"),
                view.indexOf("class=\"macro-rings\""), view.indexOf("class=\"meal-slot\""));
        assertThat(order).doesNotContain(-1).isSorted();
        assertThat(view).as("i comandi vengono dopo").doesNotContain("nutrition-actions");
        assertThat(TemplatePages.element(view, "<div class=\"meal-slot\"")).contains("id=\"pasto\"");

        Cascade css = Cascade.app();
        for (String style : List.of("bento", "galassia")) {
            assertThat(css.winner(chain(style), "min-height", PHONE).value()).as("%s: alta quanto resta fra il titolo e la barra", style)
                    .contains("var(--screen)").contains("var(--food-above)").contains("var(--food-bar)").contains("var(--barra-giu)");
            assertThat(css.winner(chain(style), "--screen", PHONE).value()).isEqualTo("100svh");
            assertThat(css.winner(chain(style, "div.nutrition-head"), "flex", PHONE).value()).as("lo spazio che avanza va alle cifre")
                    .isEqualTo("1 0 auto");
        }
    }

    /** Davide, 29/12, with two videos: the box over the rings, a hole in its place, and gone past the foot of the folder. */
    @Test
    @DisplayName("mentre si scrive il riquadro è alto quanto lasciano i tasti: niente sospeso, niente sotto, niente da scorrere")
    void writingAMeal() throws Exception {
        Cascade css = Cascade.app();
        for (String style : List.of("bento", "galassia")) {
            List<Cascade.El> frame = Cascade.chain("html[data-style=" + style + "][data-writing-meal=0]", "body", "main.app-shell",
                    "div#nutrition.nutrition-page[data-on-home]", "section.nutrition-today", "div.nutrition-frame");
            assertThat(css.winner(frame, "min-height", PHONE).value()).isEqualTo("var(--writing, 0px)");
            for (String gone : List.of("details.nutrition-next", "dl.nutrition-spent", "div.nutrition-actions", "div.meal-past")) {
                List<Cascade.El> piece = Cascade.chain("html[data-style=" + style + "][data-writing-meal=0]", "body", "main.app-shell",
                        "div#nutrition.nutrition-page[data-on-home]", "section.nutrition-today", "div.nutrition-frame", gone);
                assertThat(css.winner(piece, "display", PHONE).value()).as("%s: %s", style, gone).isEqualTo("none");
            }
        }
        assertThat(css()).contains("html[data-writing-meal], html[data-writing-meal] body { overflow: hidden; }")
                .contains("html[data-writing-meal] :is(.bottom-bar, .bar-glass, .actions-bar) { visibility: hidden; }")
                .as("sospesa sopra la pagina la tagliava il fascicolo").doesNotContain("is-raised");

        String script = ScriptSource.code(Path.of("src/main/resources/static/js/meal-box.js"));
        assertThat(script).contains("var WRITING = 'data-writing-meal';").contains("setProperty('--writing'");
        String layout = Files.readString(Path.of("src/main/resources/templates/layout.html"), StandardCharsets.UTF_8);
        assertThat(layout.indexOf("@{/js/meal-box.js}")).as("fuori dalla pagina: la home arriva anche senza ricaricare")
                .isGreaterThan(layout.indexOf("</main>"));
    }

    @Test
    @DisplayName("la casella cresce fino a tre righe e poi scorre dentro; Invio manda")
    void threeLines() throws Exception {
        assertThat(css()).containsPattern("\\.meal-form textarea\\[name=\"meal\"\\] \\{[^}]*max-height: calc\\(3 \\* 24px \\+ 2 \\* var\\(--meal-pad\\)\\);")
                .as("l'aria è bordo: nell'imbottitura il testo che scorre si vede, e ne usciva una quarta riga")
                .containsPattern("\\.meal-form textarea\\[name=\"meal\"\\] \\{[^}]*border-block-width: var\\(--meal-pad\\);[^}]*padding-block: 0;[^}]*line-height: 24px;");
        String app = ScriptSource.code(ScriptSource.APP);
        assertThat(app).contains("var GROWS = '[data-plan-autogrow], [data-grows]';")
                .contains("if (event.key !== 'Enter' || event.isComposing) return;")
                .contains("if (field.getAttribute('data-grows') !== 'send' || !field.value.trim()) return;");
    }

    private static String css() throws java.io.IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("\\s*\\n\\s*", " ");
    }
}
