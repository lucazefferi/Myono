package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Source-level contract for the daily check-up UX and security boundaries. */
class DailyCheckInComponentTest {
    private static final Path TEMPLATE =
            Path.of("src/main/resources/templates/fragments/daily-check-in.html");
    private static final Path PAGE = Path.of("src/main/resources/templates/check-up/index.html");
    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path STYLES = Path.of("src/main/resources/static/css/checkin.css");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/checkin.js");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/DailyCheckInController.java");
    private static final Path REPOSITORY =
            Path.of("src/main/java/app/hybrx/repository/DailyCheckInRepository.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V61__daily_check_in.sql");

    @Test
    @DisplayName("five required tap scales plus optional feedback collect the check-up")
    void fiveTapMetricsAndFeedback() throws IOException {
        String html = read(TEMPLATE);
        assertThat(occurrences(html, "<fieldset class=\"checkin-metric")).isEqualTo(5);
        assertThat(html).contains("type=\"radio\"").contains("required")
                .contains("th:disabled=\"${!checkInForm.complete}\"")
                .contains("type=\"checkbox\"").doesNotContain("type=\"number\"");
        // Il campo libero non e' piu' scritto qui: e' il frammento "tue considerazioni", che lo
        // disegna uguale ovunque l'atleta abbia qualcosa da aggiungere. Il tetto lo passa questa
        // schermata, e lo prende da TextLimits.CHECKIN_FEEDBACK: lo stesso numero che il server
        // applica salvando (DailyCheckIn.MAX_FEEDBACK_LENGTH), invece di un 500 scritto a mano.
        assertThat(html)
                .as("le considerazioni dell'atleta, con il tetto che applica anche il server")
                .contains("fragments/your-take :: take(")
                .contains("takeMost=${T(app.hybrx.dto.TextLimits).CHECKIN_FEEDBACK}")
                .contains("*{feedback}, ${takeMost}");
    }

    @Test
    @DisplayName("DOMS areas are hidden and disabled until soreness is greater than one")
    void domsAreasNeedMoreThanOne() throws IOException {
        String html = read(TEMPLATE);
        String script = read(SCRIPT);
        assertThat(html)
                .contains("th:hidden=\"${checkInForm.sorenessLevel == null "
                        + "or checkInForm.sorenessLevel <= 1}\"")
                .contains("th:disabled=\"${checkInForm.sorenessLevel == null "
                        + "or checkInForm.sorenessLevel <= 1}\"");
        assertThat(script)
                .contains("Number(selected.value) > 1")
                .contains("input.disabled = !enabled")
                .contains("domsAreas.hidden = !enabled")
                .contains("if (!enabled) input.checked = false");
    }

    @Test
    @DisplayName("home hides a saved check-up while the dedicated page keeps editing available")
    void homeAndDedicatedPageHaveDistinctFlows() throws IOException {
        String html = read(TEMPLATE);
        String page = read(PAGE);
        String dashboard = read(DASHBOARD);

        assertThat(html)
                .contains("th:if=\"${standaloneCheckUp == true or dailyCheckIn == null}\"")
                .contains("<details class=\"checkin-disclosure\"")
                .contains("<summary class=\"checkin-card-toggle\"")
                .contains("dailyCheckIn == null or standaloneCheckUp == true")
                .contains("${standaloneCheckUp == true} ? @{/check-up} : @{/check-in}")
                .doesNotContain("#strings.replace")
                .doesNotContain("#{checkup.");
        assertThat(page)
                .contains("#{checkin.title}")
                .contains("#{checkin.saved}")
                .doesNotContain("#{nav.home}");
        assertThat(dashboard)
                .contains("th:if=\"${checkUpSaved}\"")
                .contains("#{checkin.saved}");
    }

    @Test
    @DisplayName("the bottom sheet is native, thumb-sized and motion-safe")
    void accessibleFastInteraction() throws IOException {
        String html = read(TEMPLATE);
        String css = read(STYLES);
        assertThat(html).contains("<dialog class=\"checkin-dialog\"")
                .contains("role=\"progressbar\"").contains("data-checkin-close");
        assertThat(css).contains("min-height: 44px").contains("margin: auto auto 0")
                .contains("@media (prefers-reduced-motion: reduce)");
    }

    @Test
    @DisplayName("identity and day never come from the request, and the database enforces bounds")
    void tenantAndSchemaBoundaries() throws IOException {
        String controller = read(CONTROLLER);
        String repository = read(REPOSITORY);
        String migration = read(MIGRATION);
        assertThat(controller)
                .contains("currentUser.get().id()")
                .contains("@RequestParam(name = \"range\"")
                .doesNotContain("@RequestParam(\"userId\"")
                .doesNotContain("@RequestParam(\"day\"");
        assertThat(repository).contains("findByKeyUserIdAndKeyCheckInDate")
                .contains("findHistory")
                .contains("check_in_date BETWEEN :startDate AND :endDate")
                .contains("findLatestByUserId")
                .contains("ON CONFLICT (user_id, check_in_date) DO UPDATE");
        assertThat(migration).contains("PRIMARY KEY (user_id, check_in_date)")
                .contains("REFERENCES users(id) ON DELETE CASCADE")
                .contains("CHECK (sleep_quality BETWEEN 1 AND 5)")
                .contains("CHECK (soreness_areas_mask BETWEEN 0 AND 511)");
    }

    @Test
    @DisplayName("history uses five separate accessible series and bounded period controls")
    void historyChartsStaySeparateAndAccessible() throws IOException {
        String page = read(PAGE);
        String css = read(STYLES);
        String script = read(SCRIPT);

        assertThat(page)
                .contains("checkin.trend.days7")
                .contains("checkin.trend.days30")
                .contains("checkin.trend.days90")
                .contains("th:each=\"series : ${checkInHistory.series()}\"")
                .contains("<path class=\"checkin-chart-line\"")
                .contains("<table class=\"sr-only\"")
                .contains("data-checkin-trend-point")
                .contains("aria-label=|${point.accessibleLabel()} · ${point.value()}/5|")
                .doesNotContain("<title th:text=\"|${point.day()}")
                .doesNotContain("combinedScore");
        assertThat(css)
                .contains(".checkin-trend--sleep")
                .contains(".checkin-trend--soreness")
                .contains("@media (max-width: 620px)");
        assertThat(script)
                .contains("initialiseTrendSeries")
                .contains("event.key === 'Enter'")
                .contains("event.key === ' '");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static long occurrences(String text, String needle) {
        return Pattern.compile(Pattern.quote(needle)).matcher(text).results().count();
    }
}
