package app.myono.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** What the weeks of a finished plan changed (01/01): one read each, grouped by the database, and every one names the athlete. */
@Repository
public class FinishedPlanRepository {

    /** An exercise that went up: the heaviest set of its first workout of the plan, and the heaviest of them all. */
    public record Lift(String name, java.math.BigDecimal from, java.math.BigDecimal to) {
    }

    /** A distance run faster: the first test or race of the plan over it, and the last, in seconds. */
    public record Run(int metres, int from, int to) {
    }

    /** The sessions of the plan: how many it had, and how many were done. */
    public record Sessions(int due, int done) {
    }

    private final JdbcTemplate jdbc;

    public FinishedPlanRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Sessions sessions(UUID userId, UUID planId) {
        return jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE status = 'DONE')
                  FROM planned_sessions WHERE user_id = ? AND macro_cycle_id = ?
                """, (rs, row) -> new Sessions(rs.getInt(1), rs.getInt(2)), userId, planId);
    }

    /**
     * The exercises whose load went up between two days, the ones that grew the most first. Only ticked sets, in two workouts at
     * least; the lighter workouts do not count, and one side at a time is another exercise, as in the records.
     */
    public List<Lift> lifts(UUID userId, LocalDate from, LocalDate to, ZoneId zone, int most) {
        return jdbc.query("""
                WITH tops AS (
                    SELECT\s""" + GymRecordRepository.EXERCISE_KEY + """
                        AS key, n.single_limb, s.started_at, max(n.exercise_name) AS name, max(l.weight_kg) AS top
                      FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                      JOIN workout_sessions s ON s.id = n.session_id
                     WHERE s.user_id = ? AND s.started_at >= ? AND s.started_at < ? AND NOT s.lighter
                       AND l.completed AND l.weight_kg > 0
                     GROUP BY 1, 2, 3
                ), grown AS (
                    SELECT (array_agg(name ORDER BY started_at DESC))[1] AS name,
                           (array_agg(top ORDER BY started_at))[1] AS first, max(top) AS best
                      FROM tops GROUP BY key, single_limb HAVING count(*) > 1
                )
                SELECT name, first, best FROM grown WHERE best > first
                 ORDER BY (best - first) / first DESC, name LIMIT ?
                """, (rs, row) -> new Lift(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3)),
                userId, start(from, zone), start(to.plusDays(1), zone), most);
    }

    /** The tests and the races of running between two days: the distance that got the fastest, or none. */
    public List<Run> runs(UUID userId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT distance_m, first, last FROM (
                    SELECT distance_m, (array_agg(duration_s ORDER BY happened_on, created_at))[1] AS first,
                           (array_agg(duration_s ORDER BY happened_on DESC, created_at DESC))[1] AS last
                      FROM athlete_results
                     WHERE user_id = ? AND sport = 'RUNNING' AND happened_on BETWEEN ? AND ?
                       AND duration_s > 0 AND distance_m > 0
                     GROUP BY distance_m) each_one
                 WHERE last < first
                 ORDER BY CAST(last AS numeric) / first, distance_m LIMIT 1
                """, (rs, row) -> new Run(rs.getInt(1), rs.getInt(2), rs.getInt(3)), userId, Date.valueOf(from), Date.valueOf(to));
    }

    private static Timestamp start(LocalDate day, ZoneId zone) {
        return Timestamp.from(day.atStartOfDay(zone).toInstant());
    }
}
