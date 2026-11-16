package app.myono.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.HistoryRow;

/**
 * The athlete's whole training history, both tables at once.
 *
 * <p>A {@code UNION ALL} rather than two queries merged in Java, because the page has to be exact.
 * Reading twenty rows from each table and keeping the newest twenty gives the right first page and
 * the wrong second one: whichever table supplied more of page one has already been over-read, and
 * the offsets no longer line up. Letting PostgreSQL order the union and apply {@code LIMIT/OFFSET}
 * is both correct at every page and one round trip.
 *
 * <p>The columns are cast into a single shape by the query itself, so the two branches have the
 * same arity and types and the mapper does not have to know which one produced a row beyond the
 * {@code kind} discriminator it selects.
 *
 * <p><b>Both branches filter on user_id and it is always a bound parameter.</b> A union is exactly
 * the shape where a missing predicate on one side hands one athlete another's workouts, so the two
 * {@code WHERE} clauses are the first thing to check when reading this.
 */
@Repository
public class TrainingHistoryRepository {

    /**
     * The activity rows that are a gym session wearing a second hat.
     *
     * <p>Finishing a workout in the app writes a companion row into {@code activities}, so that an
     * hour of barbell work counts towards the weekly volume and the load figures like any other
     * training. It is the same workout twice, in two tables, on purpose.
     *
     * <p>Which the union happily listed twice. "Petto e tricipiti" appeared as a gym session and
     * again as a strength activity, on the history page and — worse — in the seven days of training
     * every coach prompt is now given, where it inflated what the athlete had actually done.
     *
     * <p>The session row wins: it has the set log, the notes and the coach's reading of them, and
     * its detail page is the one worth linking to. The companion is dropped.
     *
     * <p>Matched by existence rather than by an in-app observation alone, so a companion whose
     * session has been deleted still appears instead of vanishing from the history. The session is
     * {@link ActivitySourceRepository#SESSION_BEHIND_A}, which also finds it inside a watch's
     * workout it was merged into.
     */
    private static final String HAS_A_SESSION_BEHIND_IT = """
            SELECT 1 FROM workout_sessions s2
                     WHERE s2.user_id = a.user_id
                       AND s2.id::text = """ + ActivitySourceRepository.SESSION_BEHIND_A;

    /**
     * Both kinds of workout, newest first.
     *
     * <p>The page first, then the sets of the gym sessions on it: a {@code LATERAL} count per row of
     * the page, after the {@code LIMIT}. The two counts used to be correlated subqueries inside the
     * gym branch, before the {@code ORDER BY ... LIMIT}, and PostgreSQL ran them for every session the
     * athlete had, on every page - 68 ms and 43,500 buffers to show ten rows over three years of gym,
     * while this javadoc said "one small index scan a row over a page of twenty" (scan, giro 3,
     * S-166). Measured the same rows, in 1.5 ms. Package-private so an IT can read its plan.
     */
    static final String PAGE_SQL = historySql(false, false);

    /**
     * The same page, of one discipline (24/10, Luca: «pillole in alto per filtrare»). The filter is in each branch, before
     * the {@code LIMIT}: filtered after it, a page of ten would show the three runs among them.
     */
    static final String PAGE_OF_SPORT_SQL = historySql(false, true);

    /**
     * The same rows from an instant on, newest first, with a ceiling instead of a page.
     *
     * <p>Four prompt blocks used to read "the last 7 days", "the last 14 days" and "the last 4
     * weeks" by taking the first page - ten rows - and filtering it by date. For an athlete who trains
     * six times a week, "four weeks of habits" came out of ten days, and the proposed week stepped the
     * load up without knowing it (03/10). A window of days is a predicate on the date, in the
     * database; the limit here is a guard against a runaway importer, not the window.
     */
    static final String SINCE_SQL = historySql(true, false);

    /**
     * One text for both statements, so the two branches of the union cannot drift apart: the
     * {@code since} variant adds the date predicate to each branch and drops the offset, the {@code ofSport} one the
     * discipline: {@code workout_sessions.sport} and {@code activities.sport_type}, both never null (the gym is
     * STRENGTH, V154).
     */
    private static String historySql(boolean since, boolean ofSport) {
        String gymWhere = (since ? "\n                       AND s.started_at >= ?" : "")
                + (ofSport ? "\n                       AND s.sport = ?" : "");
        String activityWhere = (since ? "\n                       AND a.start_time >= ?" : "")
                + (ofSport ? "\n                       AND a.sport_type = ?" : "");
        String paging = since ? "LIMIT ?" : "LIMIT ? OFFSET ?";
        return app.myono.util.TextTemplate.fill("""
            WITH page AS (
                SELECT kind, id, user_id, started_at, label, sport, distance_km, duration_min, pace_s_km,
                       in_progress, live, calories
                FROM (
                    SELECT 'GYM' AS kind,
                           s.id,
                           s.user_id,
                           s.started_at,
                           s.plan_name AS label,
                           -- La palestra non scrive lo sport; una seduta a blocchi (V154) si', e si legge come
                           -- l'attivita' di quello sport.
                           CASE WHEN s.sport = 'STRENGTH' THEN NULL ELSE s.sport END AS sport,
                           -- I metri e il tempo in movimento di una corsa dal vivo (V158), nulli su ogni altra: il
                           -- ripiego se l'allenamento che ha scritto non si trova (canon, sotto).
                           (s.distance_m / 1000.0) AS distance_km,
                           CASE WHEN s.finished_at IS NULL THEN NULL
                                WHEN s.moving_s IS NOT NULL THEN s.moving_s / 60
                                ELSE (EXTRACT(EPOCH FROM (s.finished_at - s.started_at)) / 60)::int
                           END AS duration_min,
                           -- Una seduta di palestra non ha un passo, e la colonna deve esserci lo
                           -- stesso: le due meta' di una UNION hanno le stesse colonne nello stesso
                           -- ordine, e una in meno qui sposterebbe tutte quelle dopo di uno. Quello di una corsa dal
                           -- vivo entro l'ora al chilometro, come Pace.SLOWEST_S_PER_KM: dieci metri in mezz'ora non
                           -- sono un passo.
                           CASE WHEN s.distance_m > 0 AND s.moving_s / (s.distance_m / 1000.0) <= %6$s
                                THEN s.moving_s / (s.distance_m / 1000.0) END AS pace_s_km,
                           (s.finished_at IS NULL) AS in_progress,
                           (s.moving_s IS NOT NULL) AS live,
                           -- Le calorie di una seduta fatta qui stanno sull'allenamento che ha scritto (spent, sotto).
                           CAST(NULL AS integer) AS calories
                      FROM workout_sessions s
                     WHERE s.user_id = ?%3$s

                    UNION ALL

                    SELECT 'ACTIVITY' AS kind,
                           a.id,
                           a.user_id,
                           a.start_time AS started_at,
                           a.title AS label,
                           a.sport_type AS sport,
                           (a.distance_m / 1000.0) AS distance_km,
                           (%1$s / 60) AS duration_min,
                           a.avg_pace_s_km AS pace_s_km,
                           false AS in_progress,
                           false AS live,
                           a.calories
                      FROM activities a
                     WHERE a.user_id = ?
                       AND NOT EXISTS (%2$s)%4$s
                ) history
                ORDER BY started_at DESC, id DESC
                %5$s
            )
            SELECT p.kind, p.id, p.started_at, p.label, p.sport,
                   -- Una fonte per riga, non una per colonna: con l'allenamento, i suoi tre numeri, anche quelli che
                   -- non ha; senza, quelli della seduta. Colonna per colonna un orologio senza passo prendeva quello del
                   -- telefono accanto ai suoi metri (scan del lotto 1).
                   CASE WHEN canon.activity_id IS NOT NULL THEN canon.km
                        ELSE COALESCE(p.distance_km, covered.km) END AS distance_km,
                   CASE WHEN canon.activity_id IS NOT NULL THEN canon.minutes ELSE p.duration_min END AS duration_min,
                   CASE WHEN canon.activity_id IS NOT NULL THEN canon.pace ELSE p.pace_s_km END AS pace_s_km,
                   CASE WHEN p.kind = 'ACTIVITY' THEN p.id ELSE canon.activity_id END AS workout_id,
                   CASE WHEN p.kind = 'GYM' THEN sets.done END AS sets_done,
                   CASE WHEN p.kind = 'GYM' THEN sets.total END AS sets_total,
                   p.in_progress,
                   CASE WHEN p.kind = 'ACTIVITY' THEN p.calories WHEN p.live THEN canon.kcal ELSE spent.kcal END AS calories
              FROM page p
              LEFT JOIN LATERAL (
                    SELECT count(*) FILTER (WHERE l.completed)::int AS done, count(*)::int AS total
                      FROM workout_exercise_notes n
                      JOIN workout_set_logs l ON l.exercise_note_id = n.id
                     WHERE p.kind = 'GYM' AND n.session_id = p.id
              ) sets ON true
              -- I chilometri di una seduta a blocchi: le ripetute spuntate, con la distanza scritta, o quella della
              -- sua serie (V157), o quella del blocco. Dopo il LIMIT, come le serie: solo le righe della pagina.
              LEFT JOIN LATERAL (
                    SELECT NULLIF(SUM(COALESCE(r.distance_m, r.plan_distance_m, b.distance_m)), 0) / 1000.0 AS km
                      FROM workout_blocks b
                      JOIN workout_block_reps r ON r.block_id = b.id AND r.completed
                     WHERE p.kind = 'GYM' AND p.sport IS NOT NULL AND b.session_id = p.id
              ) covered ON true
              -- Una corsa dal vivo (V158) si legge come l'allenamento che ha scritto, quello che la pagina
              -- dell'attivita', la settimana e il coach leggono: i metri, il tempo in movimento (non la durata con
              -- le pause) e il passo - quelli dell'orologio, se si e' unito. Prima la seduta diceva «Corsa · 47 min»
              -- senza km, nello storico, sulla home e nel prompt (revisione del lotto 1, 10/10). Un numero solo
              -- dappertutto. Dopo il LIMIT, sull'indice delle osservazioni per fonte.
              LEFT JOIN LATERAL (
                    SELECT a.id AS activity_id, a.distance_m / 1000.0 AS km, (%1$s / 60) AS minutes,
                           a.avg_pace_s_km AS pace, a.calories AS kcal
                      FROM activity_sources src
                      JOIN activities a ON a.id = src.activity_id AND a.user_id = src.user_id
                     WHERE p.live AND src.user_id = p.user_id AND src.provider = 'IN_APP'
                       AND src.external_id = p.id::text
                     LIMIT 1
              ) canon ON true
              -- Le calorie di una seduta fatta qui (15/11, Luca: «lo storico, sì, fagli mostrare le calorie»): quelle
              -- dell'allenamento che ha scritto - la stima della palestra o delle ripetute, o le calorie dell'orologio che si
              -- e' unito -, l'osservazione dell'app che la nomina. Una corsa dal vivo le ha gia' da canon, sopra: qui no.
              -- Dopo il LIMIT, come le altre.
              LEFT JOIN LATERAL (
                    SELECT a.calories AS kcal
                      FROM activity_sources src
                      JOIN activities a ON a.id = src.activity_id AND a.user_id = src.user_id
                     WHERE p.kind = 'GYM' AND NOT p.live AND src.user_id = p.user_id AND src.provider = 'IN_APP'
                       AND src.external_id = p.id::text
                     LIMIT 1
              ) spent ON true
             ORDER BY p.started_at DESC, p.id DESC
            """, app.myono.model.ActivityTime.SQL_A, HAS_A_SESSION_BEHIND_IT,
                gymWhere, activityWhere, paging, (int) app.myono.dto.Pace.SLOWEST_S_PER_KM);
    }

    /**
     * How many workouts of each discipline, the same rows the pages list: the pills of the history and their numbers, and
     * the total of the page. Grouped in the database, a row per discipline, over the indexes on {@code user_id}.
     */
    private static final String BY_SPORT = """
            SELECT sport, sum(n)::bigint AS n
              FROM (SELECT s.sport, count(*) AS n
                      FROM workout_sessions s
                     WHERE s.user_id = ?
                     GROUP BY s.sport
                    UNION ALL
                    SELECT a.sport_type AS sport, count(*) AS n
                      FROM activities a
                     WHERE a.user_id = ? AND NOT EXISTS (""" + " " + HAS_A_SESSION_BEHIND_IT + " " + """
                     )
                     GROUP BY a.sport_type) by_sport
             GROUP BY sport
            """;

    private static final String COUNT = """
            SELECT (SELECT count(*) FROM workout_sessions WHERE user_id = ?)
                 + (SELECT count(*) FROM activities a
                     WHERE a.user_id = ? AND NOT EXISTS (""" + " " + HAS_A_SESSION_BEHIND_IT + " " + """
                     ))
            """;

    private final JdbcTemplate jdbc;

    public TrainingHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<HistoryRow> findPage(UUID userId, int limit, int offset) {
        return jdbc.query(PAGE_SQL, TrainingHistoryRepository::toRow, userId, userId, limit, offset);
    }

    /** One page of one discipline: see {@link #PAGE_OF_SPORT_SQL}. */
    public List<HistoryRow> findPage(UUID userId, String sport, int limit, int offset) {
        return jdbc.query(PAGE_OF_SPORT_SQL, TrainingHistoryRepository::toRow, userId, sport, userId, sport, limit,
                offset);
    }

    /** How many workouts of each discipline, by its name ({@code RUNNING}): see {@link #BY_SPORT}. */
    public java.util.Map<String, Long> countBySport(UUID userId) {
        java.util.Map<String, Long> counts = new java.util.HashMap<>();
        jdbc.query(BY_SPORT, rs -> {
            counts.put(rs.getString("sport"), rs.getLong("n"));
        }, userId, userId);
        return counts;
    }

    /** Every workout from {@code from} on, newest first, at most {@code limit}: see {@link #SINCE_SQL}. */
    public List<HistoryRow> findSince(UUID userId, java.time.Instant from, int limit) {
        java.sql.Timestamp since = java.sql.Timestamp.from(from);
        return jdbc.query(SINCE_SQL, TrainingHistoryRepository::toRow, userId, since, userId, since, limit);
    }

    public long count(UUID userId) {
        Long total = jdbc.queryForObject(COUNT, Long.class, userId, userId);
        return total == null ? 0 : total;
    }

    private static HistoryRow toRow(ResultSet rs, int rowNumber) throws SQLException {
        return new HistoryRow(
                HistoryRow.Kind.valueOf(rs.getString("kind")),
                rs.getObject("id", UUID.class),
                rs.getTimestamp("started_at").toInstant(),
                rs.getString("label"),
                rs.getString("sport"),
                nullableDouble(rs, "distance_km"),
                nullableInt(rs, "duration_min"),
                nullableDouble(rs, "pace_s_km"),
                nullableInt(rs, "sets_done"),
                nullableInt(rs, "sets_total"),
                rs.getBoolean("in_progress"),
                // Records are a fact about a workout's place among all the others, which this row
                // cannot know. TrainingHistoryService fills them in from one query over the account.
                null,
                rs.getObject("workout_id", UUID.class),
                nullableInt(rs, "calories"));
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
