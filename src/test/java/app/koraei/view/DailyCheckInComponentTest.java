package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The daily check-in's twenty-second contract lives across HTML, CSS, JavaScript and the write
 * boundary. These source assertions keep its non-negotiable properties visible in the fast suite.
 */
class DailyCheckInComponentTest {

    private static final Path TEMPLATE =
            Path.of("src/main/resources/templates/fragments/daily-check-in.html");
    private static final Path STYLES =
            Path.of("src/main/resources/static/css/checkin.css");
    private static final Path SCRIPT =
            Path.of("src/main/resources/static/js/checkin.js");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/koraei/controller/DailyCheckInController.java");
    private static final Path REPOSITORY =
            Path.of("src/main/java/app/koraei/repository/DailyCheckInRepository.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V61__daily_check_in.sql");

    @Test
    @DisplayName("five required tap scales collect the check-in without a keyboard")
    void fiveTapOnlyMetrics() throws IOException {
        String html = read(TEMPLATE);

        assertThat(occurrences(html, "<fieldset class=\"checkin-metric"))
                .as("sleep, fatigue, DOMS, stress and motivation")
                .isEqualTo(5);
        assertThat(html)
                .contains("type=\"radio\"")
                .contains("required")
                .contains("th:disabled=\"${!checkInForm.complete}\"")
                .contains("type=\"checkbox\"")
                .doesNotContain("<textarea")
                .doesNotContain("type=\"text\"")
                .doesNotContain("type=\"number\"");
    }

    @Test
    @DisplayName("the bottom sheet is native, thumb-sized, focusable and motion-safe")
    void accessibleFastInteraction() throws IOException {
        String html = read(TEMPLATE);
        String css = read(STYLES);
        String script = read(SCRIPT);

        assertThat(html)
                .contains("<dialog class=\"checkin-dialog\"")
                .contains("role=\"progressbar\"")
                .contains("aria-valuemin=\"0\" aria-valuemax=\"5\"")
                .contains("data-checkin-close");
        assertThat(css)
                .contains("min-height: 44px")
                .contains("margin: auto auto 0")
                .contains("@media (prefers-reduced-motion: reduce)");
        assertThat(script)
                .contains("dialog.showModal()")
                .contains("complete !== metrics.length")
                .contains("domsAreas.hidden = !show");
    }

    @Test
    @DisplayName("identity and day never come from the request, and the database enforces bounds")
    void tenantAndSchemaBoundaries() throws IOException {
        String controller = read(CONTROLLER);
        String repository = read(REPOSITORY);
        String migration = read(MIGRATION);

        assertThat(controller)
                .contains("currentUser.get().id()")
                .doesNotContain("@RequestParam");
        assertThat(repository)
                .contains("findByKeyUserIdAndKeyCheckInDate")
                .contains("ON CONFLICT (user_id, check_in_date) DO UPDATE");
        assertThat(migration)
                .contains("PRIMARY KEY (user_id, check_in_date)")
                .contains("REFERENCES users(id) ON DELETE CASCADE")
                .contains("CHECK (sleep_quality BETWEEN 1 AND 5)")
                .contains("CHECK (soreness_areas_mask BETWEEN 0 AND 511)");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static long occurrences(String text, String needle) {
        return Pattern.compile(Pattern.quote(needle)).matcher(text).results().count();
    }
}
