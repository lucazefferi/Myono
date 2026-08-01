package app.koraei.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.Locale;

import app.koraei.model.DashboardBox;

/**
 * The coach's advice on file for one dashboard box, and everything needed to decide whether it
 * still answers the question.
 *
 * @param html      the advice, already through {@code CoachReplyRenderer}
 * @param writtenAt when it was written, shown under it so nobody reads Tuesday's advice as today's
 * @param day       the athlete's local date it was written on
 * @param stale     whether something the box is about has happened since
 * @param writesToday completions spent on this box on {@code day}
 */
public record BoxAdvice(String html, Instant writtenAt, LocalDate day, boolean stale,
        int writesToday) {

    /**
     * Whether this needs rewriting, given what the box measures.
     *
     * <p>The whole point of the per-box policy: a run landing makes the last session's advice wrong
     * and leaves the eight-week volume chart's advice exactly as right as it was.
     */
    public boolean needsRewriting(DashboardBox box, LocalDate today) {
        return switch (box.refresh()) {
            case ON_EVENT -> stale;
            case DAILY -> !day.equals(today);
            case WEEKLY -> stale || !sameWeek(day, today);
            // Only the button writes this one, and the button does not consult staleness.
            case ON_REQUEST -> false;
        };
    }

    /** How many more times this box may be written today. */
    public int writesLeftToday(LocalDate today, int perDay) {
        return day.equals(today) ? Math.max(0, perDay - writesToday) : perDay;
    }

    /** ISO weeks, so Monday starts the week wherever the athlete is. */
    private static boolean sameWeek(LocalDate a, LocalDate b) {
        WeekFields iso = WeekFields.of(Locale.ROOT).ISO;
        return a.get(iso.weekBasedYear()) == b.get(iso.weekBasedYear())
                && a.get(iso.weekOfWeekBasedYear()) == b.get(iso.weekOfWeekBasedYear());
    }
}
