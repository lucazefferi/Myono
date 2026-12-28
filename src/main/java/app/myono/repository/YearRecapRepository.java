package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.model.ActivityTime;

/**
 * The counts of «Il tuo 2026» over the workouts of one athlete in a stretch of time (27/12): {@code from} is in it and
 * {@code to} is not, and both are midnights of the athlete's own zone.
 */
@Repository
public class YearRecapRepository {

    /**
     * The disciplines whose kilometres count, as {@code SportType.isDistanceBased} says them:
     * {@code TheYearCountsItsSportsTest} keeps the two in step.
     */
    static final String DISTANCE_SPORTS = "'RUNNING', 'CYCLING', 'SWIMMING', 'WALKING', 'HIKING', 'TRAIL'";

    private static final String WORKOUTS_UP_TO = """
            SELECT count(*) AS n
              FROM (SELECT 1 FROM activities
                     WHERE user_id = ? AND start_time >= ? AND start_time < ?
                     LIMIT ?) AS counted
            """;

    private static final String FIRST_WORKOUT = """
            SELECT CAST(min(start_time) AT TIME ZONE ? AS date) AS day FROM activities WHERE user_id = ?
            """;

    private static final String MONTHS = """
            SELECT CAST(EXTRACT(MONTH FROM start_time AT TIME ZONE ?) AS integer) AS month,
                   count(DISTINCT CAST(start_time AT TIME ZONE ? AS date)) AS days,
                   count(*) AS workouts
              FROM activities
             WHERE user_id = ? AND start_time >= ? AND start_time < ?
             GROUP BY month
             ORDER BY month
            """;

    private static final String BY_SPORT = """
            SELECT a.sport_type,
                   count(*) AS workouts,
                   COALESCE(sum(a.distance_m), 0) AS metres,
                   COALESCE(sum(""" + ActivityTime.SQL_A + """
                   ), 0) AS seconds,
                   count(*) FILTER (WHERE""" + " " + ActivityTime.SQL_A + " " + """
                    > 0) AS timed
              FROM activities a
             WHERE a.user_id = ? AND a.start_time >= ? AND a.start_time < ?
             GROUP BY a.sport_type
             ORDER BY a.sport_type
            """;

    private static final String LONGEST = """
            SELECT sport_type, distance_m, CAST(start_time AT TIME ZONE ? AS date) AS day
              FROM activities
             WHERE user_id = ? AND start_time >= ? AND start_time < ?
               AND distance_m > 0
               AND sport_type IN (""" + DISTANCE_SPORTS + """
             )
             ORDER BY distance_m DESC, start_time DESC, id DESC
             LIMIT 1
            """;

    private static final String GYM_SESSIONS = """
            SELECT DISTINCT session
              FROM (SELECT""" + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                    AS session
                      FROM activities a
                     WHERE a.user_id = ? AND a.start_time >= ? AND a.start_time < ?
                       AND a.sport_type = 'STRENGTH') AS behind
             WHERE session IS NOT NULL
            """;

    private static final String WEEKS = """
            SELECT DISTINCT CAST(date_trunc('week', start_time AT TIME ZONE ?) AS date) AS monday
              FROM activities
             WHERE user_id = ? AND start_time >= ? AND start_time < ?
             ORDER BY monday
            """;

    /** The runs an easy hour does not hide: of the ones as long to the kilometre, the fastest. A hand-written one is not measured. */
    private static final String FASTEST_RUNS = """
            SELECT DISTINCT ON (round(distance_m / 1000)) distance_m, duration_s
              FROM (SELECT distance_m, duration_s
                      FROM activities
                     WHERE user_id = ? AND start_time >= ? AND start_time < ?
                       AND sport_type = 'RUNNING' AND source <> 'MANUAL'
                    UNION ALL
                    SELECT distance_m, duration_s
                      FROM athlete_results
                     WHERE user_id = ? AND happened_on >= ? AND happened_on < ? AND sport = 'RUNNING') AS runs
             WHERE distance_m BETWEEN ? AND ? AND duration_s > 0
             ORDER BY round(distance_m / 1000), duration_s / distance_m
            """;

    private static final String RACES = """
            SELECT count(*) AS n
              FROM athlete_events e
             WHERE e.user_id = ? AND e.kind = 'RACE' AND e.event_on >= ? AND e.event_on < ?
               AND (EXISTS (SELECT 1 FROM athlete_results r WHERE r.event_id = e.id AND r.user_id = e.user_id)
                    OR EXISTS (SELECT 1 FROM activities a
                                WHERE a.user_id = e.user_id
                                  AND a.start_time >= CAST(e.event_on AS timestamp) AT TIME ZONE ?
                                  AND a.start_time < CAST(e.event_on + 1 AS timestamp) AT TIME ZONE ?))
            """;

    private final JdbcTemplate jdbc;

    public YearRecapRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A month with workouts, 1 to 12: the days with at least one, and all of them. */
    public record MonthRow(int month, int days, int workouts) {
    }

    /**
     * A discipline, by the name stored on its workouts.
     *
     * @param seconds the working time of all of them, by {@link ActivityTime}
     * @param timed how many have a time: what an average divides by
     */
    public record SportRow(String sport, int workouts, double metres, long seconds, int timed) {
    }

    /** The longest outing, on the athlete's day. */
    public record OutingRow(String sport, double metres, LocalDate day) {
    }

    /** A run by its distance and its time. */
    public record RunRow(double metres, int seconds) {
    }

    /** How many workouts, and it stops counting at {@code limit}: the Home only asks whether there are enough. */
    public int workoutsUpTo(UUID userId, Instant from, Instant to, int limit) {
        Integer count = jdbc.queryForObject(WORKOUTS_UP_TO, Integer.class,
                userId, Timestamp.from(from), Timestamp.from(to), limit);
        return count == null ? 0 : count;
    }

    /** The day of the athlete's first workout ever, imported ones included, or empty without one. */
    public Optional<LocalDate> firstWorkout(UUID userId, ZoneId zone) {
        return Optional.ofNullable(jdbc.queryForObject(FIRST_WORKOUT, LocalDate.class, zone.getId(), userId));
    }

    /** The months with at least one workout, January first. Read over one year: a month carries no year. */
    public List<MonthRow> months(UUID userId, ZoneId zone, Instant from, Instant to) {
        return jdbc.query(MONTHS,
                (rs, row) -> new MonthRow(rs.getInt("month"), rs.getInt("days"), rs.getInt("workouts")),
                zone.getId(), zone.getId(), userId, Timestamp.from(from), Timestamp.from(to));
    }

    /** One row per discipline, every one of them: which have kilometres worth telling is up to the caller. */
    public List<SportRow> bySport(UUID userId, Instant from, Instant to) {
        return jdbc.query(BY_SPORT,
                (rs, row) -> new SportRow(rs.getString("sport_type"), rs.getInt("workouts"),
                        rs.getBigDecimal("metres").doubleValue(), rs.getLong("seconds"), rs.getInt("timed")),
                userId, Timestamp.from(from), Timestamp.from(to));
    }

    /** The longest outing among {@link #DISTANCE_SPORTS}; of two as long, the newest. */
    public Optional<OutingRow> longest(UUID userId, ZoneId zone, Instant from, Instant to) {
        return jdbc.query(LONGEST,
                        (rs, row) -> new OutingRow(rs.getString("sport_type"),
                                rs.getBigDecimal("distance_m").doubleValue(), rs.getObject("day", LocalDate.class)),
                        zone.getId(), userId, Timestamp.from(from), Timestamp.from(to))
                .stream().findFirst();
    }

    /** The Mondays of the weeks with at least one workout, oldest first: fifty-three at most. */
    public List<LocalDate> weeks(UUID userId, ZoneId zone, Instant from, Instant to) {
        return jdbc.query(WEEKS, (rs, row) -> rs.getObject("monday", LocalDate.class),
                zone.getId(), userId, Timestamp.from(from), Timestamp.from(to));
    }

    /** The fastest run of each length to the kilometre, a race's own time included. */
    public List<RunRow> fastestRuns(UUID userId, ZoneId zone, LocalDate from, LocalDate to, double shortest, double longest) {
        return jdbc.query(FASTEST_RUNS,
                (rs, row) -> new RunRow(rs.getBigDecimal("distance_m").doubleValue(), rs.getInt("duration_s")),
                userId, Timestamp.from(from.atStartOfDay(zone).toInstant()), Timestamp.from(to.atStartOfDay(zone).toInstant()),
                userId, from, to, shortest, longest);
    }

    /**
     * The races done between two days, the second excluded: with a result, or with a workout on their day. One that was only
     * marked on the calendar may never have been run.
     */
    public int races(UUID userId, ZoneId zone, LocalDate from, LocalDate to) {
        Integer count = jdbc.queryForObject(RACES, Integer.class, userId, from, to, zone.getId(), zone.getId());
        return count == null ? 0 : count;
    }

    /**
     * The sessions logged in the app behind the gym workouts, one merged into a watch's row included. An open one has no
     * workout yet and is not here.
     */
    public List<UUID> gymSessions(UUID userId, Instant from, Instant to) {
        return jdbc.query(GYM_SESSIONS, (rs, row) -> rs.getString("session"),
                        userId, Timestamp.from(from), Timestamp.from(to))
                .stream()
                .map(ActivitySourceRepository::asSessionId)
                .flatMap(Optional::stream)
                .toList();
    }
}
