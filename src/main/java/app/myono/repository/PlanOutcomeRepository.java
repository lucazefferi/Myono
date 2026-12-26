package app.myono.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The outcome of a plan ({@code plan_outcomes}, V306, 26/12): one row when a plan is finished, left or deleted, counted by the
 * database from the plan's sessions, the workouts that did them, the race and test results, the pains and the injuries.
 *
 * <p>One statement for every closed plan of every athlete (the night) and one for a plan about to be deleted: the sums are
 * the database's work, and a row written twice is refused by {@code uq_plan_outcomes_plan}, so the first one stays.
 */
@Repository
public class PlanOutcomeRepository {

    /** The part both statements share: everything but the plan's ending and the rows it reads. */
    private static final String COLUMNS = """
            INSERT INTO plan_outcomes (id, user_id, plan_id, ending, ended_on, kind, purposes, discipline, goal,
                started_on, planned_end_on, weeks, days_per_week, sessions_due, sessions_done, sessions_skipped,
                done_minutes, done_km, done_load, target_time_s, race_time_s, tests, pains_open, pains_passed,
                injuries_started)
            SELECT gen_random_uuid(), m.user_id, m.id, e.ending, e.ended_on, m.kind, m.purposes, m.discipline, m.goal,
                m.started_on, m.race_on, GREATEST(0, CAST(CEIL((e.ended_on - m.started_on + 1) / 7.0) AS smallint)),
                m.days_per_week, s.due, s.done, s.skipped, s.minutes, s.km, s.load, m.target_time_seconds, r.race_time_s,
                t.tests, p.open, pp.passed, i.started
            FROM macro_cycles m
            """;

    /** The night: a closed plan ended at its end, or on the day it was closed if that came first. */
    private static final String ENDED_BY_CLOSING = """
            CROSS JOIN LATERAL (SELECT m.status AS ending,
                LEAST(m.race_on, CAST(m.updated_at AT TIME ZONE 'Europe/Rome' AS date)) AS ended_on) e
            """;

    /** A plan deleted while open ends today; one already closed keeps its ending. */
    private static final String ENDED_BY_DELETING = """
            CROSS JOIN LATERAL (SELECT
                CASE WHEN m.status IN ('FINISHED', 'ABANDONED') THEN m.status ELSE 'DELETED' END AS ending,
                CASE WHEN m.status IN ('FINISHED', 'ABANDONED')
                     THEN LEAST(m.race_on, CAST(m.updated_at AT TIME ZONE 'Europe/Rome' AS date))
                     ELSE CAST(? AS date) END AS ended_on) e
            """;

    /**
     * What the plan's days held: its sessions up to the end, and the workouts that did them. The race is the latest result of
     * a race linked to the plan; the tests run from {@code PlanTests.STILL_FRESH_DAYS} before the start, the first being the
     * «before»; the pains are those said during the plan, still open or passed since.
     */
    private static final String COUNTED = """
            CROSS JOIN LATERAL (
                SELECT count(*) AS due,
                       count(*) FILTER (WHERE ps.status = 'DONE') AS done,
                       count(*) FILTER (WHERE ps.status = 'SKIPPED') AS skipped,
                       COALESCE(SUM(a.duration_s) FILTER (WHERE ps.status = 'DONE'), 0) / 60 AS minutes,
                       COALESCE(SUM(a.distance_m) FILTER (WHERE ps.status = 'DONE'), 0) / 1000 AS km,
                       COALESCE(SUM(a.training_load) FILTER (WHERE ps.status = 'DONE'), 0) AS load
                FROM planned_sessions ps
                LEFT JOIN activities a ON a.id = ps.done_activity_id AND a.user_id = ps.user_id
                WHERE ps.user_id = m.user_id AND ps.macro_cycle_id = m.id AND ps.planned_on <= e.ended_on) s
            LEFT JOIN LATERAL (
                SELECT res.duration_s AS race_time_s
                FROM plan_events pe
                JOIN athlete_events ev ON ev.id = pe.event_id AND ev.user_id = pe.user_id AND ev.kind = 'RACE'
                JOIN athlete_results res ON res.event_id = ev.id AND res.user_id = ev.user_id
                WHERE pe.cycle_id = m.id AND pe.user_id = m.user_id AND res.duration_s IS NOT NULL
                ORDER BY res.happened_on DESC, res.id DESC
                LIMIT 1) r ON TRUE
            CROSS JOIN LATERAL (
                SELECT COALESCE(jsonb_agg(jsonb_build_object('on', res.happened_on, 'sport', res.sport,
                           'duration_s', res.duration_s, 'distance_m', res.distance_m, 'squat_kg', res.squat_kg,
                           'bench_kg', res.bench_kg, 'deadlift_kg', res.deadlift_kg) ORDER BY res.happened_on, res.id),
                           CAST('[]' AS jsonb)) AS tests
                FROM athlete_results res
                JOIN athlete_events ev ON ev.id = res.event_id AND ev.user_id = res.user_id AND ev.kind = 'TEST'
                WHERE res.user_id = m.user_id AND res.happened_on >= m.started_on - CAST(? AS integer)
                  AND res.happened_on <= e.ended_on) t
            CROSS JOIN LATERAL (SELECT count(*) AS open FROM pain_reports pr
                WHERE pr.user_id = m.user_id AND pr.started_on BETWEEN m.started_on AND e.ended_on) p
            CROSS JOIN LATERAL (SELECT count(*) AS passed FROM pains_passed gone
                WHERE gone.user_id = m.user_id
                  AND CAST(gone.passed_at AT TIME ZONE 'Europe/Rome' AS date) BETWEEN m.started_on AND e.ended_on) pp
            CROSS JOIN LATERAL (SELECT count(*) AS started FROM athlete_injuries ai
                WHERE ai.user_id = m.user_id AND ai.started_on BETWEEN m.started_on AND e.ended_on) i
            """;

    private static final String WRITE_THE_ENDED = COLUMNS + ENDED_BY_CLOSING + COUNTED + """
            WHERE m.status IN ('FINISHED', 'ABANDONED')
              AND NOT EXISTS (SELECT 1 FROM plan_outcomes o WHERE o.plan_id = m.id)
            ON CONFLICT (plan_id) DO NOTHING
            """;

    private static final String WRITE_BEFORE_DELETING = COLUMNS + ENDED_BY_DELETING + COUNTED + """
            WHERE m.id = ? AND m.user_id = ? AND m.status <> 'MERGED'
            ON CONFLICT (plan_id) DO NOTHING
            """;

    private final JdbcTemplate jdbc;

    public PlanOutcomeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Writes the outcome of every finished or left plan that has none, for every athlete, in one statement.
     *
     * @param testsBeforeDays how many days before the start a test still counts as the plan's «before»
     * @return how many outcomes were written
     */
    public int writeTheEnded(int testsBeforeDays) {
        return jdbc.update(WRITE_THE_ENDED, testsBeforeDays);
    }

    /**
     * Writes the outcome of one plan of this athlete before it is deleted: an open one as {@code DELETED} ending today, a
     * closed one with its own ending. Nothing for a merged plan, for one already written, or for one that is not theirs.
     *
     * @return 1 if written, 0 otherwise
     */
    public int writeBeforeDeleting(UUID userId, UUID planId, LocalDate today, int testsBeforeDays) {
        return jdbc.update(WRITE_BEFORE_DELETING, Date.valueOf(today), testsBeforeDays, planId, userId);
    }
}
