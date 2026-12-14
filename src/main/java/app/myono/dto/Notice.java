package app.myono.dto;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.UUID;

import app.myono.model.SportType;

/**
 * One line of «Notifiche» (14/12): a flame given to one of the athlete's workouts, or a new follower. {@code fresh} when
 * it came after the athlete last opened the page. A flame carries the workout it went to, which its line opens.
 */
public record Notice(Kind kind, Person who, UUID activityId, String sport, Instant at, boolean fresh) {

    /**
     * When it happened, as the line says it: minutes, hours, «ieri», then the day. {@code key} is the message, {@code count}
     * its number, {@code day} the date for the last case (null otherwise).
     */
    public record Ago(String key, long count, LocalDate day) {
    }

    /** What happened. */
    public enum Kind {
        FLAME, FOLLOW
    }

    /** The same notice, marked new or not against when the page was last opened (null: never, so all are new). */
    public Notice seenAgainst(Instant seenBefore) {
        return new Notice(kind, who, activityId, sport, at, seenBefore == null || at.isAfter(seenBefore));
    }

    /** How long ago, against the athlete's moment: under an hour in minutes, under a day in hours, then yesterday or the day. */
    public Ago ago(AthleteNow now) {
        ZonedDateTime here = now.moment();
        long minutes = Math.max(0, Duration.between(at, here.toInstant()).toMinutes());
        if (minutes < 60) {
            return new Ago("notices.minutes", minutes, null);
        }
        if (minutes < 24 * 60) {
            return new Ago("notices.hours", minutes / 60, null);
        }
        LocalDate day = at.atZone(now.zone()).toLocalDate();
        if (day.equals(now.today().minusDays(1))) {
            return new Ago("notices.yesterday", 0, null);
        }
        return new Ago(null, 0, day);
    }

    public boolean isFlame() {
        return kind == Kind.FLAME;
    }

    /** The discipline's own icon, the one every workout row draws. */
    public String sportIcon() {
        return SportType.iconFor(sportSuffix());
    }

    /** The discipline in lower case: the end of its {@code sport.*} key. */
    public String sportSuffix() {
        return sport == null ? "" : sport.toLowerCase(Locale.ROOT);
    }
}
