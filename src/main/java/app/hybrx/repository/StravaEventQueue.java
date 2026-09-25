package app.hybrx.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * The queue of Strava events waiting to be turned into workouts.
 *
 * <p>It is the {@code provider_events} table, which used to be only a receipt — one row per event
 * already seen, so a retry could be recognised as a duplicate. That was enough while the work
 * happened in an in-memory executor, and it hid two failures that only appear under load or during
 * a deploy: what is in flight is lost on restart, and an executor that rejects drops the event
 * <em>after</em> the receipt has been written, so Strava's own retry is then swallowed as a
 * duplicate and the workout never arrives.
 *
 * <p>So the row is the work now: it carries a status, how many times it has been tried, and when to
 * try next. Nothing is lost by a restart, and back-pressure means "the queue gets longer" rather
 * than "the workout disappears".
 *
 * <p><b>{@code FOR UPDATE SKIP LOCKED} is what makes a table a queue.</b> Each worker locks the rows
 * it takes and steps over rows another worker already holds instead of blocking behind them — so
 * several workers, today threads and tomorrow separate instances, share one queue with no
 * coordination. It is the same mechanism the .FIT imports have always used here, which is the reason
 * this needs no broker: a broker would add a service to keep alive for a problem one Postgres
 * already solves, and becomes the right answer the day there are two consumers.
 */
@Repository
public class StravaEventQueue {

    /** One event to import, as the poller needs it. */
    public record QueuedEvent(String dedupKey, long athleteId, long objectId, String aspect,
            short attempts) {}

    private final JdbcTemplate jdbc;

    public StravaEventQueue(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Records an event to be imported.
     *
     * <p>{@code ON CONFLICT DO NOTHING} on the deduplication key: Strava resends the same payload
     * when it does not get a prompt 200, and the same event must not become two imports. What has
     * changed is that the row now survives long enough to be worth deduplicating against — before,
     * the receipt outlived a dropped job and turned every retry into a no-op.
     *
     * @return true when this event is new and has been queued
     */
    public boolean enqueue(String dedupKey, long athleteId, long objectId, String aspect) {
        return jdbc.update("""
                INSERT INTO provider_events
                    (dedup_key, provider, provider_user_id, external_object_id, event_type,
                     status, attempts, next_attempt_at)
                VALUES (?, 'STRAVA', ?, ?, ?, 'PENDING', 0, now())
                ON CONFLICT DO NOTHING
                """, dedupKey, athleteId, objectId, aspect) == 1;
    }

    /**
     * Claims up to {@code batch} events that are due, marking them as being worked on.
     *
     * <p>One statement, because claiming has to be atomic: reading and then updating would let two
     * workers read the same row between the two. The attempt is counted here rather than at the end
     * — a process that dies mid-import must not leave a row that can be retried for ever.
     *
     * <p>The next attempt is pushed a minute out as part of claiming. That is the watchdog: if this
     * worker disappears, nothing has to notice and reset anything, the row simply becomes due again.
     */
    @Transactional
    public List<QueuedEvent> claim(int batch) {
        return jdbc.query("""
                UPDATE provider_events
                   SET attempts = attempts + 1,
                       next_attempt_at = now() + interval '1 minute'
                 WHERE dedup_key IN (
                       SELECT dedup_key FROM provider_events
                        WHERE status = 'PENDING' AND next_attempt_at <= now()
                        ORDER BY next_attempt_at
                        FOR UPDATE SKIP LOCKED
                        LIMIT ?)
                RETURNING dedup_key, provider_user_id, external_object_id, event_type, attempts
                """, this::map, batch);
    }

    /**
     * Where one row stands - {@code PENDING}, {@code DONE} or {@code FAILED} - or empty when there is
     * none, never queued or already purged.
     *
     * <p>Read by the page of a Strava workout without charts ({@code StravaCharts.askFor}), to say
     * whether they are on their way or Strava had none.
     */
    public Optional<String> statusOf(String dedupKey) {
        return jdbc.query("SELECT status FROM provider_events WHERE dedup_key = ?",
                (rs, row) -> rs.getString(1), dedupKey).stream().findFirst();
    }

    /**
     * A row that ran out of attempts, worked again from the start.
     *
     * <p>Only a {@code FAILED} one: a row still pending is already coming, and a finished one is a
     * receipt. Asked for by an athlete opening the page it was for - the moment worth one more try.
     */
    public void rearm(String dedupKey) {
        jdbc.update("""
                UPDATE provider_events
                   SET status = 'PENDING', attempts = 0, next_attempt_at = now(), last_error = NULL
                 WHERE dedup_key = ? AND status = 'FAILED'
                """, dedupKey);
    }

    /** Imported: the row stays as the receipt it also is, so a late retry is still a duplicate. */
    public void done(String dedupKey) {
        jdbc.update("UPDATE provider_events SET status = 'DONE', last_error = NULL "
                + "WHERE dedup_key = ?", dedupKey);
    }

    /**
     * Failed, and worth another go.
     *
     * <p>The wait grows with the attempts, which is what makes a queue polite to whatever is
     * failing: Strava's own rate limit is a hundred calls every fifteen minutes, so retrying a
     * refused batch immediately would spend the next window on the same refusals.
     */
    public void retryLater(String dedupKey, Duration wait, String reason) {
        jdbc.update("UPDATE provider_events SET next_attempt_at = ?, last_error = ? "
                + "WHERE dedup_key = ?",
                Timestamp.from(Instant.now().plus(wait)), trim(reason), dedupKey);
    }

    /** Out of attempts. Kept rather than deleted: a row nobody can explain is worse than a FAILED. */
    public void giveUp(String dedupKey, String reason) {
        jdbc.update("UPDATE provider_events SET status = 'FAILED', last_error = ? "
                + "WHERE dedup_key = ?", trim(reason), dedupKey);
    }

    /**
     * Drops receipts older than the window in which Strava would still resend the same event.
     *
     * <p>Only the finished ones: a PENDING row is work, and work is never cleaned up by age. At
     * most {@code limit} of them: a slice, and the caller loops ({@code SlicedPurge}, scan S-182).
     *
     * @return how many rows went
     */
    public int purgeSettledBefore(Instant cutoff, int limit) {
        return jdbc.update("""
                DELETE FROM provider_events WHERE ctid IN (
                    SELECT ctid FROM provider_events
                     WHERE status <> 'PENDING' AND received_at < ? LIMIT ?)
                """, Timestamp.from(cutoff), limit);
    }

    /**
     * Drops the PENDING receipts of athletes who no longer have a connection.
     *
     * <p>A PENDING row is work, and work is never removed by age - but work for an athlete whose
     * connection is gone can never be done: the poller finds no connection and leaves the row, so
     * it stays for ever, carrying a public Strava id and the timestamps of when that person moved.
     * Security audit of September 2026, M-3: the account-deletion path now forgets these rows too,
     * and this is the sweep for whatever was left behind before it did. At most {@code limit}: a
     * slice, like the one above.
     */
    public int purgeOrphanedPending(int limit) {
        return jdbc.update("""
                DELETE FROM provider_events WHERE ctid IN (
                    SELECT e.ctid FROM provider_events e
                     WHERE e.status = 'PENDING'
                       AND NOT EXISTS (SELECT 1 FROM provider_connections c
                                        WHERE c.provider = e.provider
                                          AND c.provider_user_id = e.provider_user_id)
                     LIMIT ?)
                """, limit);
    }

    private QueuedEvent map(ResultSet rs, int row) throws SQLException {
        return new QueuedEvent(
                rs.getString("dedup_key"),
                rs.getLong("provider_user_id"),
                rs.getLong("external_object_id"),
                rs.getString("event_type"),
                rs.getShort("attempts"));
    }

    /** The column is 300 characters, and a provider message can be longer than anything we expect. */
    private static String trim(String reason) {
        if (reason == null) {
            return null;
        }
        return reason.length() <= 300 ? reason : reason.substring(0, 300);
    }
}
