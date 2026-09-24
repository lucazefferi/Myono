package app.hybrx.util;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * "3 hours ago", and a date once that stops being useful.
 *
 * <p>A timestamp answers "when exactly", which is rarely the question. Somebody looking at their last
 * synchronisation wants to know whether it just happened, and {@code 2026-07-29 14:03 UTC} makes them
 * do arithmetic to find out. Past about a week the reverse is true: "9 days ago" is vaguer than a
 * date, and nobody counts in weeks — so it switches to {@code 29-07-2026}.
 *
 * <p>Returns a message key and one argument rather than a finished sentence, because the sentence has
 * to exist in both languages and this class has no business knowing which one is in force. The
 * template resolves it.
 *
 * <p>Singular and plural are separate keys instead of a {@code choice} format. Two keys are something
 * a translator can read; {@code {0,choice,1#hour|1<hours}} is something they will break.
 *
 * <p>The date past seven days is written in UTC, and it is the one date in the interface that still
 * is: every other one is in the athlete's zone ({@code AthleteTimeFormat}, {@code AthleteClock}).
 * It is the Strava "last synchronised" line, where a day either side decides nothing.
 */
public final class RelativeTime {

    /** Beyond this a date reads better than a count of days. */
    private static final int RELATIVE_DAYS_LIMIT = 7;

    /** Day-month-year, dot-free and unambiguous: nobody reads 29-07-2026 as a month. */
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd-MM-yyyy").withZone(ZoneOffset.UTC);

    private RelativeTime() {
    }

    /**
     * How long ago something happened, as a message key and its argument.
     *
     * @param moment the instant in question; null gives the "never" key so callers do not branch
     * @param now    passed in rather than read here, so the tests are not about the current time
     */
    public static Ago since(Instant moment, Instant now) {
        if (moment == null) {
            return new Ago("time.ago.never", "");
        }
        // A clock skew between the database and the application can put an instant slightly ahead of
        // now. "in -2 minutes" would be nonsense, so anything in the future reads as just now.
        Duration elapsed = Duration.between(moment, now);
        if (elapsed.isNegative() || elapsed.toMinutes() < 1) {
            return new Ago("time.ago.now", "");
        }
        long minutes = elapsed.toMinutes();
        if (minutes < 60) {
            return count(minutes, "time.ago.minute", "time.ago.minutes");
        }
        long hours = elapsed.toHours();
        if (hours < 24) {
            return count(hours, "time.ago.hour", "time.ago.hours");
        }
        long days = elapsed.toDays();
        if (days < RELATIVE_DAYS_LIMIT) {
            return count(days, "time.ago.day", "time.ago.days");
        }
        return new Ago("time.ago.date", DATE.format(moment));
    }

    /** The same, against the current clock. */
    public static Ago since(Instant moment) {
        return since(moment, Instant.now());
    }

    private static Ago count(long value, String singular, String plural) {
        return new Ago(value == 1 ? singular : plural, value);
    }

    /**
     * A message key and the single argument it takes.
     *
     * @param key   a key present in both bundles
     * @param value the argument; an empty string for the keys that take none, so a template never has
     *              to ask which kind it is holding
     */
    public record Ago(String key, Object value) {
    }
}
