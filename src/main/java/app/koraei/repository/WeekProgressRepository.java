package app.koraei.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.model.SportType;

/**
 * What the athlete has actually done since their week began, and which schedule is idle.
 *
 * <p>Two reads for the "next workout" card. Both are aggregates over rows this application already
 * stores — nothing new is written anywhere for this feature, which is the whole reason it needed no
 * migration.
 *
 * <p>Every statement filters on the user id, as everything in this package does (spec §7.6).
 */
@Repository
public class WeekProgressRepository {

    private final JdbcTemplate jdbc;

    public WeekProgressRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Distance and session count per sport since a given instant.
     *
     * <p>The instant is the athlete's own Monday, passed in rather than worked out here: the week
     * begins where they live, and a UTC week would move the boundary by an hour or two and start
     * counting Sunday night's run as next week's.
     *
     * <p>Grouped in the database. An athlete with a heavy month has a few dozen rows in a week and
     * reading them all to add up two numbers would be a query that gets slower the more somebody
     * trains, which is the wrong direction for a card about training.
     */
    public Map<SportType, WeekTotals> since(UUID userId, Instant weekStart) {
        Map<SportType, WeekTotals> bySport = new EnumMap<>(SportType.class);
        jdbc.query("""
                SELECT sport_type,
                       count(*)                     AS sessions,
                       COALESCE(sum(distance_m), 0) AS meters
                FROM activities
                WHERE user_id = ? AND start_time >= ?
                GROUP BY sport_type
                """,
                (java.sql.ResultSet rs) -> {
                    SportType sport = SportType.normalize(rs.getString("sport_type"));
                    int sessions = rs.getInt("sessions");
                    double meters = rs.getDouble("meters");
                    // normalize() maps unknown provider names onto our vocabulary, and two of them
                    // can land on the same value - so merge rather than overwrite.
                    bySport.merge(sport, new WeekTotals(sessions, meters),
                            (a, b) -> new WeekTotals(a.sessions() + b.sessions(),
                                    a.distanceMeters() + b.distanceMeters()));
                }, userId, java.sql.Timestamp.from(weekStart));
        return bySport;
    }

    /** One sport's week so far. */
    public record WeekTotals(int sessions, double distanceMeters) {
    }

    /**
     * Every gym schedule with the last time it was executed, longest idle first.
     *
     * <p>A {@code LEFT JOIN} rather than two queries: a schedule that has never been run is the most
     * interesting row on this list, and an inner join is exactly the mistake that would drop it.
     * {@code NULLS FIRST} puts it at the top for the same reason.
     *
     * <p>Sessions started from a schedule keep its id, so this is a real "when did you last do this
     * one" and not a guess from the name — which matters because two schedules can share a name and
     * an athlete renames them freely.
     */
    public List<IdlePlan> idlePlans(UUID userId, int limit) {
        List<IdlePlan> rows = new ArrayList<>();
        jdbc.query("""
                SELECT p.id, p.name, max(s.started_at) AS last_run
                FROM training_plans p
                LEFT JOIN workout_sessions s ON s.plan_id = p.id AND s.user_id = p.user_id
                WHERE p.user_id = ?
                GROUP BY p.id, p.name
                ORDER BY last_run ASC NULLS FIRST
                LIMIT ?
                """,
                (java.sql.ResultSet rs) -> {
                    java.sql.Timestamp lastRun = rs.getTimestamp("last_run");
                    rows.add(new IdlePlan(
                            rs.getObject("id", UUID.class),
                            rs.getString("name"),
                            lastRun == null ? null : lastRun.toInstant()));
                }, userId, limit);
        return rows;
    }

    /**
     * The schedule the athlete ran most recently, or null when none has been run.
     *
     * <p>For the library card, which marks it. Somebody with three schedules on a split does not
     * remember which one they did on Tuesday, and that is the single most useful thing the list can
     * tell them - it is what decides which one is next.
     *
     * <p>Its own query rather than a scan of {@link #idlePlans}: that one is ordered the other way
     * and capped, so the newest is exactly the row it does not return.
     */
    public UUID mostRecentlyRunPlan(UUID userId) {
        List<UUID> found = jdbc.query("""
                SELECT plan_id FROM workout_sessions
                WHERE user_id = ? AND plan_id IS NOT NULL
                ORDER BY started_at DESC
                LIMIT 1
                """,
                (rs, row) -> rs.getObject("plan_id", UUID.class), userId);
        return found.isEmpty() ? null : found.get(0);
    }

    /** One schedule and when it was last executed; {@code lastRun} null when it never was. */
    public record IdlePlan(UUID id, String name, Instant lastRun) {
    }
}
