package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A week's target is measured in days trained, not in rows.
 *
 * <p>Reported with the history open beside the dashboard: <i>"più allenamenti dello stesso tipo in
 * un giorno contano come uno ma non devono fondersi"</i>. Two runs on the Tuesday - 2,2 km in the
 * morning and 5,0 km in the evening - made a week of running on two days read as <b>3 / 3 Corsa</b>.
 * The tile said the running was done, the line listing what was still owed stopped asking for a run,
 * and the coach advised recovery on a week that had not happened.
 *
 * <p>The first attempt was to fold the two rows into one, and the athlete rejected it in the same
 * sentence: they are two runs, and the history has to keep both. So the fix is in the counting, and
 * that is what this pins.
 *
 * <p><b>Two queries, one rule.</b> There are two repositories answering "what has this athlete done
 * this week", written at different times for different cards, and both counted rows. A rule applied
 * to one of them is the version an athlete finds - this codebase has shipped that shape of bug
 * before. This test reads both statements and is what keeps them in step, in the manner of
 * {@code NoteAgeingTest}.
 */
class WeeklySessionsAreDaysTest {

    /**
     * Every method that answers "how much of this sport has been done this week", by name.
     *
     * <p>The method and not the file. Both classes hold other statements that legitimately count
     * rows - the most-frequent sport, a window function over attempts - and a test that read the
     * whole file would fail on those, which is a false alarm that gets a test deleted.
     */
    private static final List<Map.Entry<Path, String>> WEEKLY_TOTALS = List.of(
            Map.entry(Path.of("src/main/java/app/hybrx/repository/ActivityQueryRepository.java"),
                    "weekTotalsBySportSince"),
            Map.entry(Path.of("src/main/java/app/hybrx/repository/WeekProgressRepository.java"),
                    "since"));

    @Test
    @DisplayName("neither weekly total is a count of rows")
    void nobodyCountsRows() throws IOException {
        for (var totals : WEEKLY_TOTALS) {
            assertThat(sqlOf(totals.getKey(), totals.getValue()))
                    .as("%s must count the days trained, not the activities stored", totals.getValue())
                    .doesNotContain("count(*)");
        }
    }

    /**
     * And each one reads the day in the athlete's own zone.
     *
     * <p>Not a detail: an evening run in Italy is already the previous day in UTC, so counting
     * distinct UTC dates would make one Tuesday evening and one Wednesday morning into two days
     * correctly and one Monday night and one Tuesday morning into two days wrongly. The zone is a
     * bound parameter, which is what {@code AT TIME ZONE ?} is doing in both.
     */
    @Test
    @DisplayName("the day is the athlete's own, not UTC's")
    void theDayBelongsToTheAthlete() throws IOException {
        for (var totals : WEEKLY_TOTALS) {
            assertThat(sqlOf(totals.getKey(), totals.getValue()))
                    .as("%s must convert to the athlete's zone before taking the date",
                            totals.getValue())
                    .contains("AT TIME ZONE ?");
        }
    }

    /**
     * The source with its comments stripped.
     *
     * <p>Both files explain above the statement why they no longer count rows, and one of those
     * explanations contains the words {@code count(*)}. A naive scan reads the explanation and
     * passes - or fails - on the wrong text. The sixth time this project has had to say so.
     */
    private static String sqlOf(Path repository, String method) throws IOException {
        String source = Files.readString(repository, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//.*$", "");
        int opens = source.indexOf("> " + method + "(");
        assertThat(opens).as("%s must exist in %s", method, repository).isNotNegative();
        // The next member, whatever it is. Not the next javadoc: the comments have just been
        // stripped, so there is no javadoc left to find and the slice would run to the end of the
        // file - taking in the unrelated statements this scoping exists to keep out.
        int ends = source.length();
        for (String nextMember : new String[] {"\n    public ", "\n    private ", "\n    static "}) {
            int at = source.indexOf(nextMember, opens + 1);
            if (at >= 0 && at < ends) {
                ends = at;
            }
        }
        return source.substring(opens, ends);
    }
}
