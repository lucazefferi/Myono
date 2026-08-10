package app.koraei.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A week begins on the athlete's Monday, not on UTC's.
 *
 * <p>Reported at 01:15 on a Monday morning: the "this week" tile said 0% — correctly, the week had
 * just started — while the coach's paragraph three centimetres above quoted 34%. The two figures
 * came from two different definitions of the same week. The tile has always counted from the
 * athlete's Monday; the volume chart used {@code date_trunc('week', ...)}, which truncates in the
 * database session's zone, and that is UTC.
 *
 * <p>For an athlete in Rome that is two hours every Monday — one in winter — during which the chart
 * and every percentage taken from it still describe the week before. Verified against a real
 * PostgreSQL before this was written: a workout at 00:30 Rome on Monday 10/08 groups into the week
 * beginning 10/08 in the athlete's zone, and into the week beginning 03/08 in UTC.
 *
 * <p>Asserted on the statement rather than by running it, for the honest reason: this project's
 * tests do not have a database, and the query itself is exercised against the real image in CI. What
 * a source assertion can do is stop the truncation quietly going back to UTC, which is the change
 * that would reintroduce this — it compiles, it passes every mocked test, and it is invisible until
 * somebody opens the application in the two hours a week when it matters.
 */
class WeekBoundaryTest {

    private static final Path REPOSITORY =
            Path.of("src/main/java/app/koraei/repository/ActivityQueryRepository.java");
    private static final Path DASHBOARD =
            Path.of("src/main/java/app/koraei/service/DashboardService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * The grouping and the window both truncate in the athlete's zone.
     *
     * <p>Both, because getting one right and the other wrong is worse than getting both wrong: the
     * bars would be grouped by the athlete's week and the eight-week window cut at UTC's, so the
     * oldest bar would silently be a partial week.
     */
    @Test
    @DisplayName("the weekly volume query truncates weeks in the athlete's zone")
    void weeksAreTruncatedInTheAthletesZone() throws IOException {
        String source = read(REPOSITORY);

        assertThat(source)
                .as("the grouping: a week is the athlete's Monday to their Sunday")
                .contains("date_trunc('week', start_time AT TIME ZONE ?)");
        assertThat(source)
                .as("and the window that decides which weeks are drawn at all")
                .contains("date_trunc('week', now() AT TIME ZONE ?)");
        assertThat(source)
                .as("no truncation left running in the database's own zone")
                .doesNotContain("date_trunc('week', start_time)")
                .doesNotContain("date_trunc('week', now())");
    }

    /**
     * The zone reaches the statement as a parameter.
     *
     * <p>It comes from the athlete's profile, which is ultimately a string a browser sent us. There
     * is no reason for a value of that provenance to be pasted into SQL when {@code AT TIME ZONE}
     * takes a parameter perfectly well — confirmed against PostgreSQL, which types it without a
     * cast.
     */
    @Test
    @DisplayName("the zone is bound, never interpolated into the statement")
    void theZoneIsABindParameter() throws IOException {
        String source = read(REPOSITORY);

        assertThat(source).contains("String athleteZone = zone.getId();");
        assertThat(source)
                .as("a zone concatenated into the SQL would be a string from a browser in a query")
                .doesNotContain("AT TIME ZONE '\" +")
                .doesNotContain("+ zone +");
    }

    /**
     * And the label agrees with the grouping.
     *
     * <p>Half a fix is its own bug: rows grouped from the athlete's Monday, printed in UTC, would
     * render a week that starts at Rome's Monday midnight as beginning on the Sunday — a chart whose
     * bars are right and whose captions are a day out.
     */
    @Test
    @DisplayName("the bars are labelled in the same zone they were grouped in")
    void theLabelUsesTheSameZone() throws IOException {
        String source = read(DASHBOARD);

        assertThat(source).contains("WEEK_LABEL.format(week.weekStart().atZone(weekZone))");
        assertThat(source)
                .as("one lookup for the card, not one per bar")
                .contains("ZoneId weekZone = clock.zoneOf(userId);");
    }
}
