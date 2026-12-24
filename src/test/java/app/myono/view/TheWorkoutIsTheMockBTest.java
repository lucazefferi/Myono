package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
        assertThat(Files.readString(CSS, StandardCharsets.UTF_8)).as("alzati accanto alla foto, larga 96 più 8 di passo")
                .contains("details.session-exercise.is-current[open] > .session-tools {")
                .contains("  margin: -44px 0 16px 104px;");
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
                .contains("> .session-row-n[data-next]::after {");
    }

    /**
     * 23/12, Luca, with three sets done at one arm: «Braccio singolo non si illuminano le serie concluse». The grid of the
     * two ticks was left out of the pill, and kept the colours of a done set with nothing under them.
     */
    @Test
    @DisplayName("con «Braccio singolo» la serie è la stessa pillola, e le due spunte portano lo stato della serie")
    void aSetAtOneSideIsThePillToo() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        assertThat(css).doesNotContain(".session-grid-kg:not(.session-grid-sides)")
                .contains(".session-exercise .session-grid-kg > .session-row-n.is-done::before { background: var(--accent-2);")
                .contains(".session-grid-sides .plan-tick { width: 48px; min-width: 48px; }");
        String html = Files.readString(TRACKER, StandardCharsets.UTF_8);
        for (String side : java.util.List.of("toggleLeft", "toggleRight")) {
            int at = html.indexOf("name=\"" + side + "\"");
            String button = html.substring(at, html.indexOf("</button>", at));
            assertThat(button).as(side).contains("${set.completed()} ? 'is-done'").contains("'is-now is-gap'");
        }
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
}
