package app.myono.repository;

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
            Path.of("src/main/java/app/myono/repository/ActivityQueryRepository.java");
    private static final Path DASHBOARD =
            Path.of("src/main/java/app/myono/service/DashboardService.java");

    /**
     * Every week in the window is drawn, including the quiet ones.
     *
     * <p>They used to be absent, and the chart lied by omission: five bars side by side read as five
     * consecutive weeks, while the labels went 22/06, 06/07, 13/07 - a fortnight missing between the
     * first two. A progression drawn that way looks steeper than it was, which is the one thing this
     * card exists to show honestly.
     *
     * <p>Generated first and joined onto, rather than filled in afterwards in Java: the database is
     * the only place that knows where the athlete's weeks fall, and building the series anywhere
     * else means two definitions of a week boundary to keep in step.
     */
    @Test
    @DisplayName("weeks with no training are drawn as zero, not skipped")
    void emptyWeeksAreDrawn() throws IOException {
        String source = read(REPOSITORY);

        assertThat(source).contains("generate_series(");
        assertThat(source)
                .as("the training is joined onto the weeks, so a week with none still has a row")
                .contains("LEFT JOIN activities a");
        assertThat(source)
                .as("count(a.id), not count(*) - the latter counts the empty week's own row as one")
                .contains("count(a.id)")
                .doesNotContain("count(*)                       AS sessions");
    }

    /**
     * The distance counts only what the target is about.
     *
     * <p>Reported: 14 km of running and a 1.5 km walk shown as 16 km against a 12 km running goal. A
     * walk is training and belongs in the session count and the duration; it is not part of a
     * running target, and counting it there makes the one figure the card exists for wrong.
     */
    @Test
    @DisplayName("only the sports with a kilometre target count towards the distance")
    void onlyTheGoalSportsCount() throws IOException {
        assertThat(read(REPOSITORY))
                // E mai i km di uno sport «Altro» (15/11): dal vivo un motocross puo' avere quelli del GPS, e non sono
                // volume. Su PostgreSQL lo prova TheHistoryIsReadWithABoundIT.
                .contains("FILTER (WHERE (?::text[] IS NULL AND upper(a.sport_type) <> 'OTHER')")
                .contains("OR a.sport_type = ANY(?::text[])), 0) AS meters");
        assertThat(read(DASHBOARD))
                .as("the sports come from the targets the athlete actually declared")
                .contains("discipline.weeklyKm() != null")
                .contains("weeklyVolumes(userId, VOLUME_WEEKS, weekZone, countedSports)");
    }

    /**
     * And with no target declared, nothing is filtered - but the kilometres of an «Altro» sport, since 15/11, in the
     * bars and in the median alike (they are the same query).
     *
     * <p>The fallback basis is the athlete's own median weekly distance. Narrowing what feeds the
     * bars without narrowing what feeds the median would move the yardstick along with the thing
     * being measured, and every bar would sit at the same percentage it does now.
     *
     * <p>null rather than an empty array, and the difference is the whole bug it avoids: {@code =
     * ANY('{}')} matches nothing, so an athlete with no declared target would see every bar at zero.
     */
    @Test
    @DisplayName("an athlete with no declared target has nothing filtered out")
    void noTargetMeansNoFilter() throws IOException {
        assertThat(read(REPOSITORY))
                .contains("countedSports == null || countedSports.isEmpty()\n                ? null :");
    }

    /**
     * And the null it passes has to carry a type with it.
     *
     * <p>This one reached production. Written {@code WHERE ? IS NULL}, the driver sends a null with no
     * type attached, PostgreSQL has nothing to infer one from, and it rejects the entire statement:
     * <em>could not determine data type of parameter $5</em>. The array is only null for an athlete
     * who has declared no kilometre target — so every existing account was fine and every new one
     * opened its dashboard to a 500. Confirmed in psql both ways before this was written: without the
     * cast PREPARE fails, with it PREPARE succeeds.
     *
     * <p>Asserted as source text because there is no database in this suite. It is worth an assertion
     * even so: the cast reads like noise, and the next person to tidy the query is one keystroke from
     * putting the outage back.
     */
    @Test
    @DisplayName("the sport filter's null is cast, or PostgreSQL rejects the statement")
    void theNullArrayIsTyped() throws IOException {
        String source = read(REPOSITORY);

        assertThat(source)
                .as("both halves of the filter, or the untyped one fails on its own")
                .contains("?::text[] IS NULL")
                .contains("ANY(?::text[])");
        assertThat(source)
                .as("the reason has to travel with the cast")
                .contains("could not determine data type of parameter");
    }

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
                .contains("date_trunc('week', a.start_time AT TIME ZONE ?)");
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
