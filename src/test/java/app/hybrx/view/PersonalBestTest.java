package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.HistoryRow;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Properties;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The athlete's fastest time at a classic distance, marked in their history.
 *
 * <p>Small feature, three ways to make it a lie, and they are what this holds:
 *
 * <ul>
 *   <li><b>partitioned by sport.</b> The fastest 10 km of somebody's life on a bicycle is not their
 *       10 km running record;
 *   <li><b>two attempts minimum.</b> With one 10 km run in the account that run is trivially the best
 *       one. A record is something you beat, and a badge on a first attempt devalues every other badge;
 *   <li><b>the same figure the row prints.</b> The badge is decided on total duration, which is the
 *       number printed beside the distance in the same row. Deciding it on moving time would produce a
 *       badge that disagrees with the figures next to it.
 * </ul>
 *
 * <p>The tolerance either side of each distance is the fourth: no watch stops at exactly 10.00 km, and a
 * feature that only fired on a round number would never fire.
 */
class PersonalBestTest {

    private static final Path REPOSITORY =
            Path.of("src/main/java/app/hybrx/repository/ActivityQueryRepository.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/TrainingHistoryService.java");
    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/workout-history.html");
    private static final Path PAGE = Path.of("src/main/resources/templates/activity/detail.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** A row with no record on it, which is almost every row. */
    private static HistoryRow plainRow() {
        return new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(), Instant.now(),
                "Corsa", "RUNNING", 10.1, 44, 261.0, null, null, false, null);
    }

    @Test
    @DisplayName("a row knows whether it is a record, and says which distance")
    void theRowCarriesTheRecord() {
        HistoryRow plain = plainRow();
        assertThat(plain.isPersonalBest()).isFalse();

        HistoryRow best = plain.withPersonalBest("10k");
        assertThat(best.isPersonalBest()).isTrue();
        assertThat(best.personalBest()).isEqualTo("10k");
        assertThat(best.id()).as("nothing else changes").isEqualTo(plain.id());
        assertThat(plain.isPersonalBest()).as("the original is untouched: a record has no setters")
                .isFalse();
    }

    /** The three rules that keep the badge honest, read from the statement that enforces them. */
    @Test
    @DisplayName("records are per sport, need a second attempt, and break ties the same way twice")
    void theQueryIsHonest() throws IOException {
        String sql = Files.readString(REPOSITORY, StandardCharsets.UTF_8);

        assertThat(sql)
                .as("per sport, or a cyclist is handed a running record")
                .contains("PARTITION BY sport_type, bucket ORDER BY duration_s, id");
        assertThat(sql)
                .as("a record is something you beat")
                .contains("WHERE place = 1 AND attempts >= 2");
        assertThat(sql)
                .as("four classic distances, from 99% of the distance: a shorter run cannot beat a"
                        + " real one (S-076), and above there is room, because further is only slower")
                .contains("BETWEEN 4950  AND 5500  THEN '5k'")
                .contains("BETWEEN 9900  AND 10900 THEN '10k'")
                .contains("BETWEEN 20890 AND 22000 THEN 'half'")
                .contains("BETWEEN 41770 AND 43500 THEN 'marathon'")
                .doesNotContain("BETWEEN 4700");
        assertThat(sql)
                .as("nothing without a time can hold a record")
                .contains("AND a.duration_s > 0");
    }

    /**
     * The record is decided over the whole account, not over the page.
     *
     * <p>A record is a fact about a workout's place among all the others. Decided inside the page query
     * it would mean "the fastest on this page", and the badge would move as the athlete paged back
     * through their history.
     */
    @Test
    @DisplayName("the record is looked up over the account, not the twenty rows on screen")
    void theRecordIsAccountWide() throws IOException {
        assertThat(Files.readString(SERVICE, StandardCharsets.UTF_8))
                .contains("activities.personalBests(userId)")
                .as("and the page query stays one page")
                .contains("history.findPage(userId, PAGE_SIZE, wanted * PAGE_SIZE)");
    }

    /**
     * The badge is a word beside the trophy, never the trophy alone, in both languages; the distance in
     * words is on the activity page, and in the row's tooltip.
     *
     * <p>Since 26/09 the row says «Record» and not «RECORD 10K» (the rules check of cut 5, M1): the
     * distance is the figure on the same row, and «RECORD 10K» after the day and the hour did not fit
     * at 360 or 390 points, so no phone ever showed a record. The page of the activity names it whole.
     */
    @Test
    @DisplayName("the badge is a word beside the trophy, and the page names the distance, in English and Italian")
    void theBadgeIsReadable() throws IOException {
        assertThat(Files.readString(FRAGMENT, StandardCharsets.UTF_8))
                .contains("th:if=\"${workout.isPersonalBest()}\"")
                .as("icon plus word, never the icon alone")
                .contains("icon('record')")
                .contains("#{pb.row}")
                .contains("#{'pb.title.' + ${workout.personalBest()}}");
        assertThat(Files.readString(PAGE, StandardCharsets.UTF_8))
                .contains("th:if=\"${activity.isPersonalBest()}\"")
                .contains("icon('record')")
                .contains("#{'pb.title.' + ${activity.personalBest()}}");

        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            Properties labels = bundle(bundle);
            assertThat(labels).as("the word, in %s", bundle).containsKey("pb.row");
            for (String distance : new String[] {"5k", "10k", "half", "marathon"}) {
                assertThat(labels).as("%s in %s", distance, bundle).containsKey("pb.title." + distance);
            }
        }
    }

    /** Quiet in the list: a reward, not a warning, and in the athlete's own accent. */
    @Test
    @DisplayName("the badge follows the chosen palette")
    void theBadgeFollowsThePalette() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        int rule = css.indexOf(".history-pb {");
        assertThat(rule).isGreaterThan(0);

        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .as("no literal colour: the accent decides, as everywhere else")
                .contains("var(--accent-line)")
                .contains("var(--accent-soft)")
                .contains("var(--accent-ink)");
    }

    private static Properties bundle(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream stream = PersonalBestTest.class.getResourceAsStream(resource)) {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
