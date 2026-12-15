package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The ring is on the page whether or not there is anything to put in it.
 *
 * <p>It used to be drawn only when a readiness score existed, so an account with no workouts yet
 * opened on a greeting and a box asking for .FIT files — the one thing the page is built around was
 * simply absent, on the very visit where the athlete is deciding what this application is. Reported
 * as a question, which is the useful form: <em>"perché non vedo il cerchio? ci deve essere
 * sempre"</em>.
 *
 * <p>An empty ring says something ("your condition goes here, and there is nothing to read yet"); a
 * missing ring says only that this visit looks different from the last one. Nothing special is
 * needed to draw it: the offset is already the whole circumference when the score is null, and the
 * state word is already "unknown".
 */
class ReadinessRingAlwaysTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("nothing gates the ring on there being a score")
    void theRingIsNotConditional() throws IOException {
        String hero = read(HERO);
        int ring = hero.indexOf("<div class=\"readiness\"");

        assertThat(ring).as("the ring block is still there to find").isGreaterThan(0);
        assertThat(hero.substring(ring, hero.indexOf('>', ring)))
                .as("a condition here is what made a new account open on no ring at all")
                .doesNotContain("th:if")
                .doesNotContain("th:unless");
    }

    @Test
    @DisplayName("with no score the centre reads as a placeholder, not as zero")
    void theEmptyReadingIsADash() throws IOException {
        assertThat(read(HERO))
                .as("the real figure, when there is one")
                .contains("th:if=\"${summary.readiness() != null}\"")
                .as("and an em dash when there is not: zero is a reading, and it would be the worst"
                        + " one there is — this is the absence of a reading")
                .contains("th:if=\"${summary.readiness() == null}\"")
                .contains("&#8212;");
    }

    @Test
    @DisplayName("an empty ring does not light up")
    void nothingLightsAnEmptyArc() throws IOException {
        // Fino al 12/11 era la scintilla a non scoccare sopra un arco lungo zero; le scintille non ci sono piu', e in
        // Galassia e' la luce: lo script non disegna la tela su un anello a vuoto, e il solco resta un filo.
        assertThat(read(CSS))
                .contains(":root[data-style=\"galassia\"] .gauge-empty .gauge-track,\n:root[data-style=\"bento\"] .gauge-empty .gauge-track {");
        assertThat(read(Path.of("src/main/resources/static/js/app.js")))
                .contains("if (anello.querySelector('.gauge-lit') || anello.classList.contains('gauge-empty')) return;");
        assertThat(read(HERO))
                .as("and the class is put on by the server, from the same fact the empty-state card"
                        + " below is drawn from")
                .contains("${summary.hasData()} ? null : 'gauge-empty'");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
