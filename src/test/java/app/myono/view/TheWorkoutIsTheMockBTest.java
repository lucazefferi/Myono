package app.myono.view;

import static app.myono.view.Cascade.Context.PHONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The workout as the mock B Luca confirmed on 21/12 («Il tuo mock mostra ancora esecuzione vecchia»): the card being done
 * with the big photo, the sets linked, a set as one pill, the small photo on the closed rows, the commands at the foot, the
 * pen beside an added exercise's name and the target (RIR or CED) with its «?».
 */
class TheWorkoutIsTheMockBTest {

    private static final Path TRACKER = Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path CARD = Path.of("src/main/resources/templates/fragments/plan-create.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("la carta in corso, le serie legate, i bersagli e la penna sono nel tracker")
    void theTrackerDrawsTheMock() throws IOException {
        String html = Files.readString(TRACKER, StandardCharsets.UTF_8);
        assertThat(html)
                .contains("' is-current'")
                .doesNotContain("class=\"session-chain\"")
                .contains("class=\"session-ex-chips\"")
                .contains("data-rename-open")
                .doesNotContain("session-row-no");
        // Since 23/12 under the name, beside the photo (Luca: «I tre comandi in alto sotto nome esercizio»); at the foot before.
        assertThat(html.indexOf("class=\"session-tools\""))
                .as("i comandi stanno sotto il nome, prima delle serie")
                .isPositive().isLessThan(html.indexOf("class=\"session-ex-chips\""));
        // Since 29/12 one row of equal tiles, the variant among them (Davide: «troppo alta e dispersiva questa zona»).
        assertThat(Files.readString(CSS, StandardCharsets.UTF_8)).as("quattro tessere uguali, a tutta larghezza")
                .contains(".session-exercise > .session-tools.has-how.has-swap { --cols: 4; }")
                .contains("  grid-template-columns: repeat(var(--cols), minmax(0, 1fr));");
    }

    @Test
    @DisplayName("una serie è una pillola, la riga chiusa ha la foto piccola, il recupero va su due righe")
    void theSheetDrawsTheMock() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        assertThat(css)
                .contains("width: calc(100cqw + 16px);")
                .contains("details.session-exercise:not([open]) > summary > .exercise-thumb {")
                .contains(".session-ex-dots > i.is-done { background: var(--accent-2); }")
                .contains("-webkit-line-clamp: 2;");
        int closedHead = css.indexOf("details.session-exercise:not([open]) > summary > h3 {\n  display: grid;");
        assertThat(closedHead).as("la riga sotto il nome, non accanto").isPositive();
        assertThat(closedHead)
                .as("dopo la regola vecchia della riga chiusa, se no perde")
                .isGreaterThan(css.indexOf("details.session-exercise:not([open]) > summary > h3 {\n  grid-column: 1 / 3;"));
    }

    @Test
    @DisplayName("fra la serie fatta e quella da fare c'è uno stacco con «Prossima»")
    void theNextSetStandsApart() throws IOException {
        String html = Files.readString(TRACKER, StandardCharsets.UTF_8);
        assertThat(html).contains("'is-now is-gap'").contains("data-next=");
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        assertThat(css)
                .contains("> .is-gap { margin-top: 48px; }")
                .contains("> :is(.session-row-n, .session-row-x)[data-next]::after {");
    }

    @Test
    @DisplayName("la variante sotto il nome è bianca come lui (Davide, 29/12: «Variante sotto titolo in bianco»)")
    void theVariantIsWhiteLikeTheName() throws IOException {
        Cascade sheet = Cascade.app();
        for (String root : java.util.List.of("html[data-style=bento]", "html[data-style=galassia]")) {
            String[] name = {root, "body", "details.session-exercise.is-current[open]", "summary", "span.session-exercise-name"};
            assertThat(sheet.winner(chain(name, "span.session-exercise-variant"), "color", PHONE).value()).isEqualTo("var(--ink)");
        }
    }

    /**
     * 23/12, Luca, with three sets done at one arm: «Braccio singolo non si illuminano le serie concluse». The grid of the two
     * ticks was left out of the pill; since 28/12 there is no such grid (Davide: «Braccio singolo sparisce il rest»): the row
     * is the one of every set, the rest is drawn, and the tick is as big as the others.
     */
    @Test
    @DisplayName("con «Braccio singolo» la serie è la stessa pillola, con il recupero, e la spunta in due metà prende i suoi colori")
    void aSetAtOneSideIsThePillToo() throws IOException {
        Cascade sheet = Cascade.app();
        for (String root : java.util.List.of("html[data-style=bento]", "html[data-style=galassia]")) {
            String[] grid = {root, "body", "details.session-exercise.is-current[open]", "form.session-exercise-form",
                    "div.session-grid.session-grid-kg"};
            Cascade.Winner rest = sheet.winner(chain(grid, "span.session-cell.session-cell-rest.is-now"), "display", PHONE);
            assertThat(rest == null ? "" : rest.value()).as("il recupero si vede").isNotEqualTo("none");
            String empty = "button.plan-tick.is-halves.is-now";
            assertThat(Cascade.px(sheet.winner(chain(grid, empty), "width", PHONE))).isEqualTo(48);
            assertThat(Cascade.px(sheet.winner(chain(grid, empty), "height", PHONE))).isEqualTo(48);
            assertThat(sheet.winner(chain(grid, empty), "background", PHONE).value()).as("la disegna il disegno").isEqualTo("none");

            assertThat(half(sheet, grid, empty, "g.plan-tick-half", "path", "fill")).isEqualTo("transparent");
            assertThat(half(sheet, grid, empty, "g.plan-tick-half.is-full", "path", "fill")).isEqualTo("var(--accent-2)");
            assertThat(half(sheet, grid, empty, "g.plan-tick-half.is-full", "path.plan-tick-sign", "fill")).isEqualTo("none");
            assertThat(half(sheet, grid, empty, "g.plan-tick-half.is-full", "path.plan-tick-sign", "stroke"))
                    .isEqualTo("var(--on-accent-2)");
            // «La spunta di "solo braccio" perde bordo nero, mettilo anche lì» (29/12, Davide): on the pill, the coin of the others.
            String done = "button.plan-tick.is-halves.is-done";
            assertThat(half(sheet, grid, done, "g.plan-tick-half.is-full", "path", "fill")).isEqualTo("transparent");
            for (String tick : java.util.List.of(empty, done)) {
                assertThat(half(sheet, grid, tick, "g.plan-tick-half.is-full", "path", "stroke")).as(tick).isEqualTo("var(--frame)");
            }
            for (String property : java.util.List.of("background", "box-shadow")) {
                assertThat(sheet.winner(chain(grid, done), property, PHONE).value()).as(property)
                        .isEqualTo(sheet.winner(chain(grid, "button.plan-tick.is-done"), property, PHONE).value());
            }
        }
    }

    private static java.util.List<Cascade.El> chain(String[] above, String... below) {
        return Cascade.chain(java.util.stream.Stream.concat(java.util.Arrays.stream(above), java.util.Arrays.stream(below))
                .toArray(String[]::new));
    }

    private static String half(Cascade sheet, String[] grid, String tick, String half, String path, String property) {
        return sheet.winner(chain(grid, tick, "svg", half, path), property, PHONE).value();
    }

    @Test
    @DisplayName("dopo «Termina» si aspetta il coach in una schermata intera, con «Quanto hai spinto?» dentro")
    void theCoachIsAwaitedOnAScreen() throws IOException {
        String html = Files.readString(TRACKER, StandardCharsets.UTF_8);
        assertThat(html).contains("th:classappend=\"${asking} ? 'is-asking'\"").contains("#{session.summary.wait.title}");
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        int rule = css.indexOf(":root .session-comment-card:has(.ai-summary-box.is-asking) {");
        assertThat(rule).isPositive();
        assertThat(css.substring(rule, css.indexOf('}', rule))).contains("position: fixed;").contains("inset: 0;");
    }

    @Test
    @DisplayName("«Rimuovi esercizio» nella seduta è solo un contorno rosso, non un pieno")
    void removingIsAnOutline() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        int rule = css.indexOf(":root[data-style=\"bento\"] .session-exercise-remove .btn-danger:not(:disabled) {");
        assertThat(rule).isPositive();
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .contains("border: 1px solid var(--danger);").contains("background: transparent;");
    }

    @Test
    @DisplayName("la scheda ha «Quanto spingere» con il «?»")
    void theCardAsksHowHard() throws IOException {
        String html = Files.readString(CARD, StandardCharsets.UTF_8);
        assertThat(html).contains("th:fragment=\"effortField(name, effort)\"").contains("data-effort-why");
    }

    @Test
    @DisplayName("la mano di «Modificato rispetto al piano»: in alto a destra, 44 per il dito, e un tocco sul fumetto lo chiude invece di arrivare sotto")
    void theHandIsInTheCorner() throws IOException {
        Cascade sheet = Cascade.app();
        for (String root : List.of("html[data-style=bento]", "html[data-style=galassia]")) {
            List<Cascade.El> hand = Cascade.chain(root, "body", "details.card.session-exercise.is-current[open]",
                    "details.explain.session-changed");
            assertThat(sheet.winner(hand, "position", Cascade.Context.PHONE).value()).isEqualTo("absolute");
            assertThat(Cascade.px(sheet.winner(hand, "top", Cascade.Context.PHONE))).isEqualTo(8);
            assertThat(Cascade.px(sheet.winner(hand, "right", Cascade.Context.PHONE))).isEqualTo(8);
            List<Cascade.El> tap = Cascade.chain(root, "body", "details.card.session-exercise.is-current[open]",
                    "details.explain.session-changed", "summary");
            assertThat(Cascade.px(sheet.winner(tap, "width", Cascade.Context.PHONE))).isEqualTo(44);
            assertThat(Cascade.px(sheet.winner(tap, "height", Cascade.Context.PHONE))).isEqualTo(44);
            assertThat(sheet.winner(Cascade.chain(root, "body", "div.fumetto.is-list"), "pointer-events", Cascade.Context.PHONE)
                    .value()).isEqualTo("auto");
        }
    }
}
