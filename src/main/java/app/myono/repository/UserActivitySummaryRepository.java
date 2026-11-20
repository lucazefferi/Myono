package app.myono.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Cross-athlete queries used by the nightly batch.
 *
 * <p>Deliberately narrow. Every other repository is tenant-scoped by design; this one answers
 * "who has been here recently?" across all athletes, which only a scheduled job has any business
 * asking. Keeping it in one small class makes that exception visible rather than hidden among
 * ordinary queries.
 */
@Repository
public class UserActivitySummaryRepository {

    private final JdbcTemplate jdbc;

    public UserActivitySummaryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Athletes who have done anything at all since the given moment.
     *
     * <p>It used to read {@code activities} alone, and that was the right question when the only
     * thing the nightly batch could observe was training. It is the wrong one now: an athlete who
     * weighs in every morning, fills in the check-up every evening and logs every meal, but whose
     * watch has not recorded a run this week, was not "active" and so was never looked at — the
     * coach could not learn anything about them precisely in the weeks they were giving it the most
     * to learn from.
     *
     * <p>Four tables, union-ed rather than joined: each one is a small index scan over its own date
     * column, and a {@code DISTINCT} over the four is cheaper than an outer join across them.
     *
     * @param since   the moment activities are counted from
     * @param sinceDay the same span for the three tables that store a day rather than an instant.
     *     A day, not an instant, because that is what those rows hold; the batch runs at three in
     *     the morning and one extra day of slack costs a read that finds nothing.
     * @return their ids; the batch then works one athlete at a time, each through the normal
     *     tenant-scoped services
     */
    public List<UUID> findEngagedSince(Instant since, LocalDate sinceDay) {
        // One probe per athlete and table, on the (user_id, date) indexes each of them has. The UNION
        // this replaces filtered on the date alone, which no index starts from, so every night it
        // read all four tables for every athlete (scan S-043). This costs a few index lookups per
        // account, and stops at the first table that answers.
        // Active accounts only: a suspended one is locked out on purpose, and a pending one never
        // came in - neither has anything to send to the provider at night (scan, giro 3, S-171).
        return jdbc.queryForList("""
                SELECT u.id FROM users u
                 WHERE u.account_status = 'ACTIVE'
                   AND (EXISTS (SELECT 1 FROM activities a
                                WHERE a.user_id = u.id AND a.start_time >= ?)
                    OR EXISTS (SELECT 1 FROM weight_entries w
                                WHERE w.user_id = u.id AND w.weighed_on >= ?)
                    OR EXISTS (SELECT 1 FROM daily_check_ins c
                                WHERE c.user_id = u.id AND c.check_in_date >= ?)
                    OR EXISTS (SELECT 1 FROM nutrition_entries n
                                WHERE n.user_id = u.id AND n.logged_on >= ?))
                """,
                UUID.class,
                java.sql.Timestamp.from(since),
                java.sql.Date.valueOf(sinceDay),
                java.sql.Date.valueOf(sinceDay),
                java.sql.Date.valueOf(sinceDay));
    }

    /**
     * Lo stesso conto di {@link #findEngagedSince} per un atleta solo (20/11): chi lo chiede sa se il lavoro del mattino lo
     * aspetta. Le stesse quattro sonde, ognuna su un indice dell'atleta.
     */
    public boolean isEngagedSince(UUID userId, Instant since, LocalDate sinceDay) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM users u
                 WHERE u.id = ? AND u.account_status = 'ACTIVE'
                   AND (EXISTS (SELECT 1 FROM activities a
                                WHERE a.user_id = u.id AND a.start_time >= ?)
                    OR EXISTS (SELECT 1 FROM weight_entries w
                                WHERE w.user_id = u.id AND w.weighed_on >= ?)
                    OR EXISTS (SELECT 1 FROM daily_check_ins c
                                WHERE c.user_id = u.id AND c.check_in_date >= ?)
                    OR EXISTS (SELECT 1 FROM nutrition_entries n
                                WHERE n.user_id = u.id AND n.logged_on >= ?)))
                """,
                Boolean.class,
                userId,
                java.sql.Timestamp.from(since),
                java.sql.Date.valueOf(sinceDay),
                java.sql.Date.valueOf(sinceDay),
                java.sql.Date.valueOf(sinceDay)));
    }
}
