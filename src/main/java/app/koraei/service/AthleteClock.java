package app.koraei.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.AthleteProfile;
import app.koraei.repository.UserAccountRepository;

/**
 * Which day it is for one athlete.
 *
 * <p>Everything dated in this application used to be dated in UTC, and for a Roman athlete that
 * means the day turns over at one or two in the morning. Between midnight and then the nutrition
 * monitor still showed yesterday's meals against yesterday's targets and the expenditure had not
 * gone back to zero — reported, understandably, as "the counters are stuck". Nothing was stuck. The
 * boundary was in the wrong place.
 *
 * <p>So there is now one place that answers the question, and every daily figure asks it: the
 * nutrition day, the entry ceiling, today's energy expenditure. A second implementation of "today"
 * is how two numbers on the same screen come to disagree about which day it is.
 *
 * <p>The zone comes from the athlete's own account, reported by their browser. When it is not known
 * the configured default applies — a stated approximation rather than a guess dressed up as
 * knowledge, and still far closer than UTC for everyone this application currently serves.
 */
@Service
public class AthleteClock {

    private static final Logger log = LoggerFactory.getLogger(AthleteClock.class);

    private final UserAccountRepository users;
    private final ZoneId defaultZone;

    public AthleteClock(UserAccountRepository users,
            @Value("${app.time-zone:Europe/Rome}") String defaultZone) {
        this.users = users;
        this.defaultZone = zoneOrNull(defaultZone) == null ? ZoneId.of("Europe/Rome")
                : ZoneId.of(defaultZone);
    }

    /**
     * The zone for a profile already in hand, with no further reads.
     *
     * <p>The form every caller on a rendered page should use: the profile has been fetched once for
     * the request, and asking the database again for one string is how a page render creeps back up
     * to four reads of the same row.
     */
    public ZoneId zoneOf(AthleteProfile profile) {
        ZoneId zone = profile == null ? null : zoneOrNull(profile.timeZone());
        return zone == null ? defaultZone : zone;
    }

    /** The athlete's zone, or the configured default when they have not reported one. */
    @Transactional(readOnly = true)
    public ZoneId zoneOf(UUID userId) {
        ZoneId zone = users.findById(userId)
                .map(account -> zoneOrNull(account.getTimeZone()))
                .orElse(null);
        return zone == null ? defaultZone : zone;
    }

    /** Today, where the athlete is. */
    public LocalDate today(UUID userId) {
        return LocalDate.now(zoneOf(userId));
    }

    /** The same, from a profile already read. */
    public LocalDate today(AthleteProfile profile) {
        return LocalDate.now(zoneOf(profile));
    }

    /**
     * The instant their day began: local midnight, as a point on the timeline.
     *
     * <p>What a query comparing against {@code start_time} needs. Computed through the zone rather
     * than by subtracting a fixed offset, so it stays right across a daylight-saving change — the
     * one night a year when a hand-rolled "midnight minus two hours" is silently an hour out.
     */
    public Instant startOfToday(AthleteProfile profile) {
        ZoneId zone = zoneOf(profile);
        return LocalDate.now(zone).atStartOfDay(zone).toInstant();
    }

    /**
     * The same instant for an athlete whose profile the caller does not already hold.
     *
     * <p>For {@link AiBudgetGuard}, which needs the athlete's midnight to know when their daily
     * allowance resets and has no reason to read a whole profile for it.
     */
    public Instant startOfToday(UUID userId) {
        ZoneId zone = zoneOf(userId);
        return LocalDate.now(zone).atStartOfDay(zone).toInstant();
    }

    /**
     * Stores a zone reported by a browser.
     *
     * <p>Validated against the JVM's own list before anything is written: the value arrives from a
     * request, so it is exactly the kind of string that must never reach a column unchecked. Anything
     * unrecognised is dropped without an error — a browser reporting a zone this JVM has not heard of
     * is not something to interrupt the athlete about.
     *
     * @return whether the account was changed
     */
    @Transactional
    public boolean rememberZone(UUID userId, String reportedZone) {
        ZoneId zone = zoneOrNull(reportedZone);
        if (zone == null) {
            log.debug("Ignoring unrecognised time zone reported for user {}", userId);
            return false;
        }
        return users.findById(userId).map(account -> {
            if (zone.getId().equals(account.getTimeZone())) {
                return false;
            }
            account.setTimeZone(zone.getId());
            log.info("Time zone for user {} recorded as {}", userId, zone.getId());
            return true;
        }).orElse(false);
    }

    /**
     * A zone id, or null.
     *
     * <p>{@code ZoneId.of} accepts offsets like "+02:00" as well as region ids, and an offset stored
     * here would be wrong for half the year — it cannot know about summer time. Requiring membership
     * of the region list rules that out along with everything else malformed.
     */
    private static ZoneId zoneOrNull(String value) {
        if (value == null || value.isBlank() || !ZoneId.getAvailableZoneIds().contains(value)) {
            return null;
        }
        return ZoneId.of(value);
    }
}
