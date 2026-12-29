package app.myono.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.BeatenLift;
import app.myono.dto.GymRecord;

/**
 * Il carico più alto che l'atleta ha davvero sollevato, esercizio per esercizio.
 *
 * <p>Chiesto così: <i>«record palestra deve inserire il peso massimo usato in ogni esercizio
 * presente nelle varie schede»</i>.
 *
 * <p><b>Calcolato, non copiato.</b> Non c'è nessuna tabella dei massimali da tenere in pari con le
 * serie: si legge quello che l'atleta ha registrato allenandosi. Una seconda copia divergerebbe, e
 * il giorno che diverge nessuno sa quale ha ragione — è la stessa regola scritta per i record di
 * corsa e per {@code athlete_results}.
 *
 * <p><b>Solo le serie spuntate.</b> Un carico scritto nel campo e mai eseguito è un'intenzione, non
 * un massimale: la scheda dice «panca 100 kg» e l'atleta ha fatto 80. Contare il numero scritto
 * vorrebbe dire un record che non è mai stato sollevato, che è il tipo di dato che fa perdere
 * fiducia in tutta la pagina.
 *
 * <p><b>Il nome è quello registrato nella seduta</b>, non quello della scheda: una scheda
 * rinominata o cancellata non deve riscrivere la storia di cosa è stato fatto. È lo stesso motivo
 * per cui {@code workout_exercise_notes} si porta dietro il nome invece di puntarlo.
 */
@Repository
public class GymRecordRepository {

    private final JdbcTemplate jdbc;

    public GymRecordRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Which exercise a row of a workout is, as {@link app.myono.dto.ExerciseKey} says it: one copy for every query here. */
    private static final String EXERCISE_KEY = """
            coalesce('v:' || lower(n.variant) || '|', '')
                           || CASE WHEN n.catalog_id IS NOT NULL
                                THEN 'c:' || n.catalog_id
                                ELSE 'n:' || lower(btrim(n.exercise_name)) END""";

    /**
     * The strongest ticked set of every exercise in every workout of this athlete in a stretch of time, for
     * {@code SetEffort} (23/12): its kg raised by its reps up to 30, or the reps alone without a load. By
     * {@link app.myono.dto.ExerciseKey#slot}: one side at a time and both sides are two histories, and so are a loaded and
     * an unloaded set. One row per slot and workout, so each workout is measured against those before it; one read,
     * grouped by the database. What is older than {@code from} is one row per slot, with the day of the last: only its top
     * is read, because a record is on all the history (29/12).
     */
    public List<app.myono.dto.SetBest> bestSets(UUID userId, java.time.Instant from, java.time.Instant until) {
        return jdbc.query("""
                SELECT\s""" + EXERCISE_KEY + """
                        AS key,
                       n.single_limb,
                       (l.weight_kg IS NOT NULL AND l.weight_kg > 0) AS loaded,
                       max(s.started_at) AS at,
                       max(CASE WHEN l.weight_kg > 0
                                THEN l.weight_kg * (1 + least(r.reps, 30) / 30.0)
                                ELSE r.reps END) AS best,
                       max(CASE WHEN l.weight_kg > 0 THEN l.weight_kg ELSE r.reps END) AS top
                  FROM workout_set_logs l
                  JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                  JOIN workout_sessions s ON s.id = n.session_id
                 CROSS JOIN LATERAL (SELECT CAST(substring(l.reps FROM '^\\s*(\\d{1,4})') AS integer) AS reps) r
                 WHERE s.user_id = ?
                   AND s.started_at < ?
                   AND l.completed
                   AND r.reps > 0
                 GROUP BY 1, 2, 3, CASE WHEN s.started_at >= ? THEN s.started_at END
                """,
                (rs, row) -> new app.myono.dto.SetBest(
                        app.myono.dto.ExerciseKey.slot(rs.getString("key"), rs.getBoolean("single_limb"),
                                rs.getBoolean("loaded")),
                        rs.getTimestamp("at").toInstant(), rs.getBigDecimal("best").doubleValue(),
                        rs.getBigDecimal("top").doubleValue()),
                userId, java.sql.Timestamp.from(until), java.sql.Timestamp.from(from));
    }

    /**
     * Un record per esercizio, dal carico più alto.
     *
     * <p><b>Una query, e il conto lo fa il database.</b> Le finestre raggruppano dentro a
     * PostgreSQL leggendo per l'indice {@code (user_id, started_at)} della seduta; uno stream su
     * tutte le serie di un anno per trovarne quindici è la prima forma che {@code CLAUDE.md} dice
     * di non scrivere.
     *
     * <p>Il nome è confrontato senza maiuscole e senza spazi ai bordi, perché «Panca piana» e
     * «panca piana » sono lo stesso esercizio battuto in due sedute diverse — e due righe identiche
     * a occhio in un elenco di record sono esattamente ciò che fa dire «questa pagina è sbagliata».
     *
     * <p><b>E dal 04/10 un esercizio collegato al catalogo è uno solo</b>, comunque si chiamasse
     * ({@code catalog_id}, V139): «Panca piana» in una scheda e «Bench press» in un'altra sono un
     * record, con il nome dell'ultima seduta. Un esercizio sostituito per oggi ({@code replaced_from}) porta l'id del
     * sostituto, o il suo nome: è un esercizio come gli altri, e non conta per quello che ha sostituito (08/10).
     *
     * <p>Il giorno è quello dell'atleta, non quello UTC (scan S-045): una seduta finita dopo
     * mezzanotte a Roma era un record del giorno prima.
     *
     * @param placeholder il nome con cui nasce un esercizio aggiunto, che non è un esercizio: tutti
     *     quelli mai rinominati diventavano un record solo, un curl e uno squat insieme (giro 3, M-5)
     */
    public List<GymRecord> bestLifts(UUID userId, java.time.ZoneId zone, String placeholder) {
        return jdbc.query("""
                WITH lifted AS (
                    SELECT\s""" + EXERCISE_KEY + """
                            AS key,
                           (array_agg(n.exercise_name || coalesce(' · ' || n.variant, '')
                                      ORDER BY s.started_at DESC))[1] AS latest_name,
                           max(s.started_at) AS latest_at,
                           l.weight_kg,
                           (s.started_at AT TIME ZONE ?)::date AS on_day
                      FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                      JOIN workout_sessions s ON s.id = n.session_id
                     WHERE s.user_id = ?
                       AND l.completed
                       AND l.weight_kg IS NOT NULL
                       AND l.weight_kg > 0
                       AND lower(btrim(n.exercise_name)) <> lower(?)
                     -- on_day by its alias, not the expression again: written twice, the zone is two
                     -- parameters, PostgreSQL cannot know they are the same, and it refuses the
                     -- SELECT for a column not in the GROUP BY. Caught by ARecordIsOnTheAthletesDayIT.
                     GROUP BY key, l.weight_kg, on_day
                ), ranked AS (
                    SELECT key, weight_kg, on_day,
                           first_value(latest_name) OVER (PARTITION BY key ORDER BY latest_at DESC) AS shown,
                           row_number() OVER (
                               PARTITION BY key ORDER BY weight_kg DESC, on_day) AS place
                      FROM lifted
                )
                SELECT shown, weight_kg, on_day,
                       CASE WHEN key LIKE 'c:%' THEN substr(key, 3) END AS catalog_id
                  FROM ranked WHERE place = 1
                 ORDER BY weight_kg DESC, shown
                """,
                (rs, row) -> new GymRecord(
                        rs.getString("shown"),
                        rs.getBigDecimal("weight_kg"),
                        rs.getObject("on_day", java.time.LocalDate.class),
                        rs.getString("catalog_id")),
                zone.getId(), userId, placeholder);
    }

    /**
     * The lines of {@link #bestLifts} as they stood the day before {@code to}, where the load was lifted from {@code from}
     * on and beats an earlier one (27/12). The load beaten is the heaviest before {@code from}, or of the first day ever:
     * a first attempt beats nothing, and counting it would make a record of every new exercise.
     */
    public List<BeatenLift> liftsBeaten(UUID userId, java.time.ZoneId zone, String placeholder, java.time.LocalDate from,
            java.time.LocalDate to) {
        java.sql.Date firstDay = java.sql.Date.valueOf(from);
        return jdbc.query("""
                WITH lifted AS (
                    SELECT\s""" + EXERCISE_KEY + """
                            AS key,
                           (array_agg(n.exercise_name || coalesce(' · ' || n.variant, '')
                                      ORDER BY s.started_at DESC))[1] AS latest_name,
                           max(s.started_at) AS latest_at,
                           l.weight_kg,
                           (s.started_at AT TIME ZONE ?)::date AS on_day
                      FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                      JOIN workout_sessions s ON s.id = n.session_id
                     WHERE s.user_id = ?
                       AND s.started_at < ?
                       AND l.completed
                       AND l.weight_kg IS NOT NULL
                       AND l.weight_kg > 0
                       AND lower(btrim(n.exercise_name)) <> lower(?)
                     GROUP BY key, l.weight_kg, on_day
                ), ranked AS (
                    SELECT key, weight_kg, on_day,
                           first_value(latest_name) OVER (PARTITION BY key ORDER BY latest_at DESC) AS shown,
                           first_value(weight_kg) OVER (
                               PARTITION BY key ORDER BY on_day, weight_kg DESC) AS first_kg,
                           max(weight_kg) FILTER (WHERE on_day < ?) OVER (PARTITION BY key) AS before_kg,
                           row_number() OVER (
                               PARTITION BY key ORDER BY weight_kg DESC, on_day) AS place
                      FROM lifted
                )
                SELECT shown, weight_kg, on_day,
                       CASE WHEN key LIKE 'c:%' THEN substr(key, 3) END AS catalog_id,
                       COALESCE(before_kg, first_kg) AS was_kg
                  FROM ranked
                 WHERE place = 1 AND on_day >= ? AND weight_kg > COALESCE(before_kg, first_kg)
                 ORDER BY weight_kg DESC, shown
                """,
                (rs, row) -> new BeatenLift(
                        new GymRecord(
                                rs.getString("shown"),
                                rs.getBigDecimal("weight_kg"),
                                rs.getObject("on_day", java.time.LocalDate.class),
                                rs.getString("catalog_id")),
                        rs.getBigDecimal("was_kg")),
                zone.getId(), userId, java.sql.Timestamp.from(to.atStartOfDay(zone).toInstant()), placeholder,
                firstDay, firstDay);
    }
}
