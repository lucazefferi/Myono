package app.koraei.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import app.koraei.model.PlannedSession;
import app.koraei.model.PlannedStatus;
import app.koraei.model.SportType;

/**
 * One athlete's dated intentions.
 *
 * <p>Every finder takes the tenant id, as everything in this package does (spec §7.6). There is
 * deliberately no way to read a planned session by its id alone: the id travels in a URL, and a
 * lookup without the athlete is how somebody else's week becomes readable to anyone who guesses.
 *
 * <p>Ordered by day and then by time, with the timeless sessions first inside a day. That order is
 * written in JPQL rather than in a derived method name because "nulls first" cannot be spelled in
 * one, and the alternative — sorting in Java after the fetch — would be a second definition of the
 * order for somebody to change independently of this one.
 */
public interface PlannedSessionRepository extends JpaRepository<PlannedSession, UUID> {

    Optional<PlannedSession> findByIdAndUserId(UUID id, UUID userId);

    /**
     * A span of days, in the order the athlete reads them.
     *
     * <p>The span is in the athlete's own calendar and is worked out by the caller: this repository
     * is given two dates and never a zone, so exactly one place decides where an athlete's day
     * begins. Bounded rather than open-ended for the same reason every list here is — a page that
     * grows with the account eventually stops loading.
     */
    @Query("""
            select p from PlannedSession p
            where p.userId = :userId and p.plannedOn between :from and :to
            order by p.plannedOn asc, p.plannedAt asc nulls first
            """)
    List<PlannedSession> between(UUID userId, LocalDate from, LocalDate to);

    /**
     * The next few still open, soonest first.
     *
     * <p>From a day rather than from an instant: a session planned for this morning is still the next
     * one at eleven o'clock, and dropping it at midday would blank the card on the day it matters
     * most.
     *
     * <p>Three, because the dashboard shows one and the page shows the week; a fourth would be
     * fetched to be thrown away.
     */
    @Query("""
            select p from PlannedSession p
            where p.userId = :userId and p.status = app.koraei.model.PlannedStatus.PLANNED
              and p.plannedOn >= :from
            order by p.plannedOn asc, p.plannedAt asc nulls first
            limit 3
            """)
    List<PlannedSession> nextOpen(UUID userId, LocalDate from);

    /**
     * The sessions still open on a day and in a discipline: the candidates a landed workout fulfils.
     *
     * <p>Only {@code PLANNED} rows. A session the athlete deliberately skipped must not be revived by
     * a workout that happens to share its day, and one already fulfilled must not be fulfilled again
     * by a second workout — that second workout is training on top of the plan, which is a different
     * fact and one the coach should be able to see as such.
     */
    List<PlannedSession> findByUserIdAndPlannedOnAndSportAndStatus(
            UUID userId, LocalDate day, SportType sport, PlannedStatus status);

    /**
     * The sessions a particular workout closed, for when that workout is deleted.
     *
     * <p>By the activity id rather than by the day: only the session this workout actually fulfilled
     * goes back to open. A second session on the same day, closed by a different workout, is none of
     * this one's business.
     *
     * <p>A list rather than an Optional. Nothing should ever record two sessions against one workout —
     * fulfilment takes the oldest open match and closes exactly one — but a repository that returns
     * one row and finds two throws, and the athlete would meet that as an error page on a delete.
     */
    List<PlannedSession> findByUserIdAndDoneActivityId(UUID userId, UUID doneActivityId);

    /** How many are still open, for the per-athlete ceiling. Counted rather than fetched and sized. */
    long countByUserIdAndStatus(UUID userId, PlannedStatus status);
}
