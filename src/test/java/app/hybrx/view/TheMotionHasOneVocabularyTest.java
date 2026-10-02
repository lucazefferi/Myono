package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il movimento ha un vocabolario solo (Luca, 02/10, dai mock «Hybrx in movimento»): tre durate e due curve in
 * {@code :root}, e le animazioni nuove li usano invece di scrivere i loro millisecondi. Il primo uso è la seduta
 * trascinata nell'agenda, che si ingrandisce sotto il dito - «Le icone spostabili nella settimana si devono
 * ingrandire di più quando premute per spostarle».
 */
class TheMotionHasOneVocabularyTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("tre durate e due curve, dichiarate una volta")
    void theVocabularyIsDeclared() throws IOException {
        String css = css();
        assertThat(css).contains("--motion-tap: 120ms;").contains("--motion-in: 240ms;")
                .contains("--motion-big: 420ms;")
                .contains("--ease-snap: cubic-bezier(.34, 1.56, .64, 1);")
                .contains("--ease-exit: cubic-bezier(.4, 0, 1, 1);");
        assertThat(css.split("--motion-in:", -1).length - 1).as("una volta sola").isEqualTo(1);
    }

    @Test
    @DisplayName("la seduta trascinata si ingrandisce con lo scatto del sistema, e non con «riduci movimento»")
    void theDraggedSessionGrows() throws IOException {
        String css = css();
        assertThat(css).contains(".agenda-item .agenda-disc {\n"
                + "  transition: transform var(--motion-in) var(--ease-snap)");
        assertThat(css).containsPattern("\\.agenda-item\\.is-dragging \\.agenda-disc \\{\\s*transform: scale\\(1\\.6\\);");
        assertThat(css).containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.agenda-item \\.agenda-disc \\{ transition: none; \\}");
    }
}
