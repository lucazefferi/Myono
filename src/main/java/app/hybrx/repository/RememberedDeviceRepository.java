package app.hybrx.repository;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The one thing Spring's own {@code persistent_logins} repository cannot do: forget by age.
 *
 * <p>Spring writes and reads that table and deletes by username; nothing in it ever deletes by
 * date. So "a remembered device lasts thirty days" was a property of the cookie alone - the browser
 * stopped sending it - while the row, with the athlete's email and the last time each device was
 * used, stayed in the table for ever. Security audit of September 2026, M-2.
 *
 * <p>Its own class rather than a method on the token repository bean, because that bean is
 * Spring's {@code JdbcTokenRepositoryImpl} and subclassing it to add a query would tie a
 * housekeeping delete to the class Spring may reshape at the next major.
 */
@Repository
public class RememberedDeviceRepository {

    private final JdbcTemplate jdbc;

    public RememberedDeviceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Removes at most {@code limit} remembered devices not used since the cutoff, whoever they
     * belonged to. A slice: the caller loops ({@code SlicedPurge}, scan S-182).
     */
    public int deleteUnusedBefore(Instant cutoff, int limit) {
        return jdbc.update("""
                DELETE FROM persistent_logins WHERE ctid IN (
                    SELECT ctid FROM persistent_logins WHERE last_used < ? LIMIT ?)
                """, Timestamp.from(cutoff), limit);
    }
}
