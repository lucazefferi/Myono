package app.koraei.repository;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The one row saying where Strava is delivering.
 *
 * <p>No user id on any statement here, which is the exception that proves the rule everywhere else
 * in this package: a push subscription belongs to the application, not to an athlete. There is
 * exactly one, the database enforces that with the primary key, and nothing an athlete can do
 * reaches it.
 *
 * <p><b>Every method swallows its failures.</b> This is startup plumbing for a feature that
 * degrades to manual sync, and it must never be the reason the application will not boot or the
 * reason a webhook 500s. A missing table on a half-migrated deployment reads as "we do not know
 * yet", which is the same thing an empty table means and leads to the same behaviour: ask Strava.
 */
@Repository
public class StravaSubscriptionRepository {

    private static final Logger log = LoggerFactory.getLogger(StravaSubscriptionRepository.class);

    private final JdbcTemplate jdbc;

    public StravaSubscriptionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The id we last registered, or empty when we have never registered one. */
    public Optional<Long> find() {
        try {
            return jdbc.query("SELECT id FROM strava_subscription",
                            (rs, row) -> rs.getLong("id"))
                    .stream().findFirst();
        } catch (RuntimeException unavailable) {
            log.warn("Could not read the stored Strava subscription: {}", unavailable.toString());
            return Optional.empty();
        }
    }

    /**
     * Records the subscription Strava is delivering to.
     *
     * <p>An upsert on the single row: the second boot updates rather than colliding, and the
     * callback url comes along so an operator reading the table can see which deployment it was
     * registered for.
     */
    public void save(long subscriptionId, String callbackUrl) {
        try {
            jdbc.update("""
                    INSERT INTO strava_subscription (only_row, id, callback_url, updated_at)
                    VALUES (true, ?, ?, now())
                    ON CONFLICT (only_row)
                    DO UPDATE SET id = excluded.id,
                                  callback_url = excluded.callback_url,
                                  updated_at = now()
                    """, subscriptionId, callbackUrl);
        } catch (RuntimeException unavailable) {
            // The id is still held in memory for this process, so push notifications work until the
            // next restart. Losing the write costs one extra call to Strava on the next boot.
            log.warn("Could not store Strava subscription {}: {}",
                    subscriptionId, unavailable.toString());
        }
    }
}
