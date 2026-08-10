package app.koraei.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.UUID;

import app.koraei.model.PlannedSession;
import app.koraei.model.PlannedStatus;
import app.koraei.model.SportType;

/**
 * One planned session, as a page shows it.
 *
 * <p>A DTO rather than the entity, which is a rule here and not a preference: templates never see a
 * JPA entity, so nothing can lazy-load mid-render and no template can reach a field it has no
 * business reading.
 *
 * <p>The formatting lives in this record instead of in the template because every one of these
 * decisions has a wrong answer that looks fine. A missing time must print nothing rather than
 * midnight; a distance must print "8 km" and not "8.0 km"; a weekday must come from the athlete's
 * own locale rather than from a hard-coded list. Each of those is one method here and one expression
 * in the page.
 *
 * @param planName the gym routine's name when the session points at one, else null — resolved by the
 *     service, because a template asking for it row by row is a query per row
 */
public record PlannedSessionView(
        UUID id, SportType sport, LocalDate plannedOn, LocalTime plannedAt,
        BigDecimal distanceKm, Short durationMin, UUID planId, String planName,
        String note, PlannedStatus status) {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    public static PlannedSessionView of(PlannedSession session, String planName) {
        return new PlannedSessionView(
                session.getId(), session.getSport(), session.getPlannedOn(), session.getPlannedAt(),
                session.getDistanceKm(), session.getDurationMin(), session.getPlanId(), planName,
                session.getNote(), session.getStatus());
    }

    /** The message-key suffix for the discipline, so no template spells a sport of its own. */
    public String sportSuffix() {
        return sport.name().toLowerCase(Locale.ROOT);
    }

    /**
     * The weekday in the athlete's language — "giovedì", "Thursday".
     *
     * <p>From Java's own locale data rather than eight message keys per language: the names of the
     * days are not something this application should be maintaining a translation of.
     *
     * @param locale the request's locale, which is the athlete's chosen language
     */
    public String dayName(Locale locale) {
        return plannedOn.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
    }

    /** "13/08", for the line under the weekday. */
    public String dayLabel() {
        return DAY.format(plannedOn);
    }

    /** "18:30", or an empty string when the athlete only committed to a day. */
    public String timeLabel() {
        return plannedAt == null ? "" : CLOCK.format(plannedAt);
    }

    public boolean hasTime() {
        return plannedAt != null;
    }

    public boolean hasDistance() {
        return distanceKm != null;
    }

    public boolean hasDuration() {
        return durationMin != null;
    }

    public boolean hasPlan() {
        return planId != null && planName != null;
    }

    public boolean hasNote() {
        return note != null && !note.isBlank();
    }

    /**
     * "8 km", never "8.0 km".
     *
     * <p>{@code stripTrailingZeros} then {@code toPlainString}: the column is a one-decimal numeric,
     * so a whole number arrives as {@code 8.0} and would be shown that way. The tenth matters when
     * somebody plans 8.5 and is noise when they plan 8.
     */
    public String distanceLabel() {
        return distanceKm == null ? "" : distanceKm.stripTrailingZeros().toPlainString();
    }

    public boolean isOpen() {
        return status == PlannedStatus.PLANNED;
    }

    public boolean isDone() {
        return status == PlannedStatus.DONE;
    }

    /**
     * Still open, and the day has passed.
     *
     * <p>Shown differently rather than hidden: a session nobody did and nobody skipped is the most
     * useful thing on this page, and quietly dropping it would make the page a record of successes.
     *
     * @param today the athlete's today, passed in because this record does not know where they are
     */
    public boolean isOverdue(LocalDate today) {
        return isOpen() && today != null && plannedOn.isBefore(today);
    }

    /** Today or tomorrow, which read better than a date. Null for anything further out. */
    public String nearnessKey(LocalDate today) {
        if (today == null) {
            return null;
        }
        if (plannedOn.equals(today)) {
            return "planned.today";
        }
        return plannedOn.equals(today.plusDays(1)) ? "planned.tomorrow" : null;
    }
}
