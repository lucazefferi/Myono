package app.koraei.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "3 hours ago" until it stops helping, then a date.
 *
 * <p>Every case passes its own {@code now}, so none of these tests is about the clock they run on —
 * the bug this avoids is the one where a suite starts failing at midnight.
 */
class RelativeTimeTest {

    private static final Instant NOW = Instant.parse("2026-07-29T15:00:00Z");

    private static RelativeTime.Ago ago(Duration elapsed) {
        return RelativeTime.since(NOW.minus(elapsed), NOW);
    }

    @Test
    @DisplayName("minutes, hours and days, each with its own singular")
    void countsUpwards() {
        assertThat(ago(Duration.ofSeconds(20)).key()).isEqualTo("time.ago.now");
        assertThat(ago(Duration.ofMinutes(1))).isEqualTo(new RelativeTime.Ago("time.ago.minute", 1L));
        assertThat(ago(Duration.ofMinutes(45))).isEqualTo(new RelativeTime.Ago("time.ago.minutes", 45L));
        assertThat(ago(Duration.ofHours(1))).isEqualTo(new RelativeTime.Ago("time.ago.hour", 1L));
        assertThat(ago(Duration.ofHours(3))).isEqualTo(new RelativeTime.Ago("time.ago.hours", 3L));
        assertThat(ago(Duration.ofHours(23))).isEqualTo(new RelativeTime.Ago("time.ago.hours", 23L));
        assertThat(ago(Duration.ofDays(1))).isEqualTo(new RelativeTime.Ago("time.ago.day", 1L));
        assertThat(ago(Duration.ofDays(2))).isEqualTo(new RelativeTime.Ago("time.ago.days", 2L));
    }

    /** Each boundary checked from both sides, because that is where an off-by-one lives. */
    @Test
    @DisplayName("the boundaries fall where they are meant to")
    void switchesUnitsAtTheRightMoment() {
        assertThat(ago(Duration.ofSeconds(59)).key()).isEqualTo("time.ago.now");
        assertThat(ago(Duration.ofSeconds(60)).key()).isEqualTo("time.ago.minute");
        assertThat(ago(Duration.ofMinutes(59)).key()).isEqualTo("time.ago.minutes");
        assertThat(ago(Duration.ofMinutes(60)).key()).isEqualTo("time.ago.hour");
        assertThat(ago(Duration.ofHours(24)).key()).isEqualTo("time.ago.day");
        assertThat(ago(Duration.ofDays(6)).key()).isEqualTo("time.ago.days");
        assertThat(ago(Duration.ofDays(7)).key()).isEqualTo("time.ago.date");
    }

    @Test
    @DisplayName("past a week it is a UTC date, day-month-year")
    void becomesADate() {
        RelativeTime.Ago old = ago(Duration.ofDays(40));

        assertThat(old.key()).isEqualTo("time.ago.date");
        assertThat(old.value()).isEqualTo("19-06-2026");
    }

    /**
     * A clock a few seconds ahead of the database would otherwise produce "in -1 minutes", which is
     * the kind of thing that only ever appears in production.
     */
    @Test
    @DisplayName("an instant in the future reads as just now, not as a negative")
    void toleratesClockSkew() {
        assertThat(RelativeTime.since(NOW.plusSeconds(30), NOW).key()).isEqualTo("time.ago.now");
    }

    @Test
    @DisplayName("never synchronised is a state, not a null to handle at every call site")
    void handlesNever() {
        assertThat(RelativeTime.since(null, NOW).key()).isEqualTo("time.ago.never");
    }

    /** Every key it can return has to exist in both bundles, or the athlete sees the key itself. */
    @Test
    @DisplayName("every key it produces is translated")
    void everyKeyIsTranslated() {
        for (String suffix : new String[] {"now", "minute", "minutes", "hour", "hours", "day",
                "days", "date", "never"}) {
            assertThat(bundle("/messages.properties")).containsKey("time.ago." + suffix);
            assertThat(bundle("/messages_it.properties")).containsKey("time.ago." + suffix);
        }
    }

    private static Properties bundle(String resource) {
        Properties properties = new Properties();
        try (InputStream stream = RelativeTimeTest.class.getResourceAsStream(resource)) {
            assertThat(stream).as("bundle " + resource).isNotNull();
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("could not read " + resource, e);
        }
        return properties;
    }
}
