package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * No template prints a clock time through Thymeleaf's own formatter.
 *
 * <p>Reported as "the clock is two hours behind", and it was, on every page at once. Every
 * timestamp here is an {@code Instant}, which has no time of day until a zone is applied, and
 * {@code #temporals.format} applies {@code ZoneId.systemDefault()} — UTC in a container. A run
 * finished at 23:36 in Rome printed as 21:36 in the chat, the history, the meal log and the last
 * session.
 *
 * <p>Attaching the zone at the call site does not help: Thymeleaf re-zones whatever it is given to
 * its own default, so a {@code ZonedDateTime} in Rome comes out in UTC just the same. The only fix
 * is to keep the formatting out of the dialect, which is what {@code AthleteTimeFormat} does.
 *
 * <p>So this is a ban, not a review. A single {@code #temporals.format} added to a new page would
 * reintroduce the bug on that page alone, and nothing on screen would say which zone a time was in
 * — the reason it took a user report to find in the first place.
 */
class TemplateTimeZoneTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /**
     * The one exemption, and it is not a clock time.
     *
     * <p>The chat's day separator formats a {@code LocalDate} that {@code ChatDay} has already
     * resolved in the athlete's zone. A date with no zone attached cannot be shifted by one.
     */
    private static final String DAY_SEPARATOR = "#temporals.format(day.date()";

    @Test
    @DisplayName("no page formats an instant through #temporals")
    void nothingFormatsAnInstantWithTemporals() throws IOException {
        List<String> offenders;
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            offenders = files
                    .filter(path -> path.toString().endsWith(".html"))
                    .flatMap(TemplateTimeZoneTest::linesUsingTemporals)
                    .toList();
        }

        assertThat(offenders)
                .as("use ${when.format(instant, 'HH:mm')}: #temporals prints the server's zone")
                .isEmpty();
    }

    @Test
    @DisplayName("the formatter that replaced it is the one in the model")
    void theReplacementIsWired() throws IOException {
        String advice = Files.readString(
                Path.of("src/main/java/app/koraei/controller/ThemeAdvice.java"), StandardCharsets.UTF_8);

        assertThat(advice).contains("@ModelAttribute(\"when\")");
        assertThat(advice)
                .as("the zone has to come from the athlete's account, not a constant")
                .contains("clock.zoneOf(");
    }

    private static Stream<String> linesUsingTemporals(Path page) {
        try {
            String[] lines = Files.readString(page, StandardCharsets.UTF_8).split("\n");
            return Stream.of(lines)
                    .filter(line -> line.contains("#temporals.format("))
                    .filter(line -> !line.contains(DAY_SEPARATOR))
                    .map(line -> page.getFileName() + ": " + line.trim());
        } catch (IOException unreadable) {
            throw new IllegalStateException("Could not read " + page, unreadable);
        }
    }
}
