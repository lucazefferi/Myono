package app.myono.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.StoryFacts;

/**
 * The four or five numbers a share card needs, in one statement.
 *
 * <p>The alternative was to reuse the detail services the two pages already have. It would have
 * worked and it would have been wrong: the gym one loads every exercise with every set and every
 * note in order to count the completed ones, which is a lot of rows to move across the wire so that
 * a picture can say "24". The database counts better than we do.
 *
 * <p><b>One query for both kinds of workout, and for both names the same workout answers to.</b>
 * Finishing a workout in the application writes a companion {@code activities} row, so that an hour
 * of barbell work counts towards the weekly volume like any other training — which means a gym
 * session has two ids, and the two places the card opens from hold different ones: the dashboard
 * knows the activity, a row of the history knows the session. Rather than two endpoints, and a
 * caller deciding which table an id belongs to — a decision nobody can make from a URL — the query
 * accepts either and resolves the companion itself.
 *
 * <p><b>The query filters on the athlete, and the id alone never selects a row.</b> This is the
 * shape the whole application uses — ownership inside the query, not a check above it — and it is
 * the reason changing a UUID in the address bar reaches nothing.
 */
@Repository
public class StoryFactsRepository {

    /**
     * One workout, whichever table it started in.
     *
     * <p><b>Three things are decided here rather than later.</b> (The heart rate was a fourth: the card stopped
     * printing it on 01/10 - Luca: «togli fc media» - and the query stopped reading it.)
     *
     * <p>The <b>sets</b> are counted only for a companion row, joined the way the history page
     * joins them — {@code s.id::text = a.external_id}, comparing the id cast to text and never the
     * column cast to uuid, because {@code external_id} also holds ids like "en-3" and
     * casting those would fail the whole query.
     *
     * <p>Il <b>volume</b> è contato qui come le serie, e con lo stesso giro di tabelle:
     * ripetizioni × carico sulle serie spuntate. {@code reps} è un {@code VARCHAR}, quindi il
     * filtro tiene fuori «max» e le parole — quella serie resta fuori dal totale invece di far
     * fallire l'intera query — e una forbice «8-10» conta per il più basso, come nella carta della
     * home (S-074). Per un'attività che non è una seduta la
     * sottoquery non trova righe e risponde zero, che è la stessa cosa che dice una seduta a corpo
     * libero: nessun chilo sollevato, nessuna colonna.
     *
     * <p>The <b>calories</b> are read, never recomputed: the estimate is written once when the
     * workout is finished, so the card and the history cannot disagree. A session finished before
     * that estimate existed simply has none, and the card shows two figures instead of three.
     *
     * <p>The session is {@link ActivitySourceRepository#SESSION_BEHIND_A}, compared as <b>text</b>
     * and never cast: {@code external_id} also holds ids like "en-3", and casting it to uuid
     * would fail the whole query on the first athlete who has one. It finds the session inside a
     * watch's workout it was merged into, where the row itself says HEALTH_CONNECT (round 3, C-1).
     */
    private static final String ONE = """
            SELECT a.id AS activity_id,
                   -- La palestra e' una seduta dietro E lo sport della palestra: una corsa dal vivo (10/10) o una scheda a
                   -- blocchi hanno la seduta dietro anche loro, e uscivano con tempo e calorie al posto di km e passo,
                   -- senza la corona (revisione dell'architetto del lotto 1).
                   ((""" + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                   ) IS NOT NULL AND a.sport_type = 'STRENGTH') AS gym,
                   a.distance_m,
                   """ + " " + app.myono.model.ActivityTime.SQL_A + " " + """
                    AS duration_s,
                   a.avg_pace_s_km,
                   a.calories,
                   (SELECT count(*) FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                      JOIN workout_sessions s ON s.id = n.session_id
                     WHERE s.user_id = a.user_id
                       AND s.id::text = """ + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                       AND l.completed)::int AS sets_done,
                   (SELECT count(DISTINCT n.id) FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                      JOIN workout_sessions s ON s.id = n.session_id
                     WHERE s.user_id = a.user_id
                       AND s.id::text = """ + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                       AND l.completed)::int AS exercises_done,
                   (SELECT COALESCE(round(SUM(CAST(substring(l.reps from '^[0-9]{1,4}') AS integer) * l.weight_kg
                                              * CASE WHEN n.single_limb THEN 2 ELSE 1 END)), 0)
                      FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                      JOIN workout_sessions s ON s.id = n.session_id
                     WHERE s.user_id = a.user_id
                       AND s.id::text = """ + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                       AND l.completed
                       AND l.weight_kg IS NOT NULL
                       AND l.reps ~ '^[0-9]{1,4}(-[0-9]{1,4})?$')::int AS volume_kg
              FROM activities a
             WHERE a.user_id = ?
               AND (a.id = ? OR """ + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                = ?)
            """;

    private final JdbcTemplate jdbc;

    public StoryFactsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param id either the activity's own id, as the dashboard card has it, or the id of the gym
     *     session behind it, as a row of the history has it
     */
    public Optional<StoryFacts> find(UUID id, UUID userId) {
        List<StoryFacts> rows = jdbc.query(ONE, (rs, row) -> new StoryFacts(
                rs.getObject("activity_id", UUID.class),
                rs.getBoolean("gym"),
                nullableDouble(rs, "distance_m"),
                nullableInt(rs, "duration_s"),
                nullableDouble(rs, "avg_pace_s_km"),
                nullableInt(rs, "calories"),
                nullableInt(rs, "sets_done"),
                nullableInt(rs, "exercises_done"),
                nullableInt(rs, "volume_kg")),
                userId, id, id.toString());
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    // getDouble/getInt return 0 for SQL NULL, so wasNull() is what tells a missing figure from
    // a recorded zero. Same two helpers as TrainingHistoryRepository, for the same reason.
    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
