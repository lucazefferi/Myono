package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * No endless animation runs on a shape inside an SVG drawing (15/12, Luca: «Android lo scorrimento è ancora pessimo», «Anche su
 * iPhone»). An animation on a path is restyled, laid out and painted on the main thread at every frame, forever: the twinkling
 * stars of the home kept the page busy at 60 frames a second while nothing moved, and the parts juddered while they slid. A
 * drawing that must move moves whole, as its own {@code <svg>}, and the compositor does it.
 */
class NoDrawingAnimatesInsideTest {

    private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^{}]*)\\}");
    private static final Pattern SHAPE_LAST = Pattern.compile(
            "(?:^|[\\s>+~])(path|circle|ellipse|line|polyline|polygon|rect|g|use|text|tspan|stop)(?:[.:\\[][^\\s>+~]*)?\\s*$");

    @Test
    @DisplayName("nessuna animazione infinita sulle forme dentro un disegno")
    void noEndlessAnimationOnAShape() throws IOException {
        for (String sheet : List.of("app.css", "checkin.css", "live.css", "health-sync.css", "year-recap.css")) {
            Path file = Path.of("src/main/resources/static/css", sheet);
            if (!Files.exists(file)) {
                continue;
            }
            String css = Files.readString(file, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
            assertThat(offenders(css)).as(sheet).isEmpty();
        }
    }

    @Test
    @DisplayName("le stelline brillano ognuna nel suo disegno")
    void theStarsTwinkleWhole() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(css).contains(".ico-ai > svg, .ico-magic > svg {")
                .containsPattern("@keyframes magic-twinkle \\{[^}]*transform: scale\\(1\\)");
        assertThat(offenders(".ico-ai path { animation: magic-twinkle 2.4s ease-in-out infinite; }"))
                .as("the rule of before is caught").isNotEmpty();
    }

    private static List<String> offenders(String css) {
        List<String> found = new ArrayList<>();
        Matcher rule = RULE.matcher(css);
        while (rule.find()) {
            String body = rule.group(2);
            if (!body.contains("infinite") || !body.matches("(?s).*\\banimation(-name)?\\s*:.*")) {
                continue;
            }
            for (String selector : rule.group(1).split(",")) {
                if (SHAPE_LAST.matcher(selector.trim()).find()) {
                    found.add(selector.trim());
                }
            }
        }
        return found;
    }
}
