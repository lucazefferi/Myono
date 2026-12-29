package app.myono.dto;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether what was done is what the schedule asked, when it asks a range: ten repetitions of «10-15» are the schedule followed,
 * not changed. Compared as text they were different, and «Modificato rispetto al piano» stood on almost every exercise since the
 * schedules ask ranges (29/12, Davide). Asked by the card and by what the coach reads of a set; app.js has the same rule.
 */
public final class PlannedRange {

    private static final Pattern RANGE = Pattern.compile("\\s*(\\d{1,4})\\s*[-–]\\s*(\\d{1,4})\\s*");
    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}");

    private PlannedRange() {
    }

    /** The same text, or a whole number inside the range the schedule wrote. */
    public static boolean holds(String planned, String done) {
        if (planned == null || done == null) {
            return Objects.equals(planned, done);
        }
        if (planned.strip().equals(done.strip())) {
            return true;
        }
        Matcher range = RANGE.matcher(planned);
        return range.matches() && NUMBER.matcher(done.strip()).matches()
                && holds(Integer.valueOf(range.group(1)), Integer.valueOf(range.group(2)), Integer.valueOf(done.strip()));
    }

    /** The planned rest, or one up to the longest the schedule allows («90-120»); {@code upTo} null for a single one. */
    public static boolean holds(Short from, Short upTo, Short done) {
        if (from == null || done == null) {
            return Objects.equals(from, done);
        }
        return holds(from.intValue(), upTo == null ? from.intValue() : upTo.intValue(), done.intValue());
    }

    private static boolean holds(Integer from, Integer upTo, Integer done) {
        return done >= from && done <= upTo;
    }
}
