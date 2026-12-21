package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il campo del titolo della cartolina e la misura dei pezzi (Luca, 20/12, con la cattura: «Il box del titolo è troppo piccolo,
 * inoltre gli elementi sono ridimensionabili fino a un certo punto poi si blocca, devono poter essere messi anche più piccoli»).
 * Sul sorgente, perché le prove non hanno un browser; il campo e il pizzico sono stati guardati in Chromium a 360 punti.
 */
class TheStoryTitleAndPiecesSizeTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");

    /**
     * Le storie del feed (14/12) hanno un nome `.story-name` largo al più 68 pixel, e il campo del titolo della cartolina porta
     * la stessa classe: una regola con `.story-name` da sola lo stringeva a 68 pixel, «4x800» tagliato a «‹800». Ogni regola su
     * quella classe dice di quale dei due parla.
     */
    @Test
    @DisplayName("nessuna regola su .story-name da sola: il nome del feed non stringe il campo del titolo")
    void theFeedNameDoesNotCapTheTitleField() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher rule = Pattern.compile("([^{}]+)\\{").matcher(css);
        while (rule.find()) {
            for (String selector : rule.group(1).split(",")) {
                String s = selector.strip();
                if (s.matches(".*(?<![\\w-])\\.story-name(?![\\w-]).*")) {
                    assertThat(s).as("selettore «%s»", s).matches(".*(\\.story[ .>]|\\.story-dialog ).*\\.story-name.*");
                }
            }
        }
    }

    @Test
    @DisplayName("i pezzi si stringono fino a un quinto, con due dita e con la rotella")
    void thePiecesShrinkToAFifth() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(script).contains("var PEZZO_MIN = 0.2;")
                .doesNotContain("Math.max(0.5, Math.min(3,");
        assertThat(script.split("Math\\.max\\(PEZZO_MIN, Math\\.min\\(PEZZO_MAX,", -1)).hasSize(3);
    }
}
