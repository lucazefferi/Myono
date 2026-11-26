package app.myono.repository;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Come si usa l'app, per le pagine degli admin (V246; DECISIONI 2026-11-21 (8), regole 9 e 10): le aperture per atleta e
 * giorno ({@code app_opens}), i contatori anonimi per funzione e giorno ({@code feature_uses}), e le letture della pagina
 * «App».
 *
 * <p><b>Le letture della pagina «App» non sono di un atleta</b>, di proposito, come {@code AiCallRepository
 * .countCappedAcrossAllUsers}: rispondono a una domanda sull'applicazione intera, la pagina la vede solo un admin
 * ({@code AdminGate}), e tornano conteggi e nient'altro - nessun id, nessuna riga, nessun nome. Una query per domanda, mai
 * una per atleta o per funzione (src/main/java/app/myono/repository/CLAUDE.md).
 *
 * <p><b>Senza gli admin</b> (25/11, Luca: «Escludi Davide e Luca dai conteggi sul pannello admin>app. Vogliamo vedere cosa
 * fanno gli utenti non i founder e creatori»): ogni lettura prende le email di {@code ADMIN_ACCOUNTS}
 * ({@code AdminAccounts.emails}) e lascia fuori le righe dei loro account attivi, con la regola di
 * {@code AdminAccounts.isAdmin} (l'email in minuscolo, come l'indice unico, e l'account attivo). I contatori anonimi non
 * sanno di chi sono, e per loro gli admin non si contano quando succede ({@code FeatureUses.count}).
 */
@Repository
public class AppUsageRepository {

    private final JdbcTemplate jdbc;

    public AppUsageRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------- le scritture ----------

    /**
     * Un'apertura dell'app di questo atleta in questo giorno: la riga nasce con 1, o cresce di uno, e l'ora dell'ultimo
     * accesso dell'account ({@code users.last_seen_at}, V247) diventa adesso, e il suo dispositivo ({@code users.last_seen_on},
     * V255) quello di questa apertura: {@code IPHONE}, {@code ANDROID} o {@code WEB}, il nome di {@code AppOpens.Device}.
     * Un'istruzione sola, una andata e ritorno. La
     * riga la crea il database (ON CONFLICT), perché due aperture insieme - due schede del browser - non la possono creare
     * tutte e due.
     */
    public void countAnOpening(java.util.UUID userId, LocalDate day, Instant at, String device) {
        jdbc.update("""
                WITH seen AS (UPDATE users SET last_seen_at = ?, last_seen_on = ? WHERE id = ?)
                INSERT INTO app_opens (user_id, day, opens) VALUES (?, ?, 1)
                ON CONFLICT (user_id, day) DO UPDATE SET opens = app_opens.opens + 1
                """, java.sql.Timestamp.from(at), device, userId, userId, Date.valueOf(day));
    }

    /**
     * L'ora dell'ultimo accesso, adesso, e da dove: un accesso con la password, che non è un'apertura contata (V247, V255).
     */
    public void markSeen(java.util.UUID userId, Instant at, String device) {
        jdbc.update("UPDATE users SET last_seen_at = ?, last_seen_on = ? WHERE id = ?", java.sql.Timestamp.from(at),
                device, userId);
    }

    /**
     * Gli usi contati in memoria, scritti in un'istruzione sola: una riga per giorno e funzione, che nasce o cresce. Un
     * elenco vuoto non scrive niente.
     *
     * @param days     i giorni, uno per riga
     * @param features le chiavi, nello stesso ordine
     * @param uses     gli usi, nello stesso ordine, ognuno maggiore di zero
     */
    public void addUses(List<LocalDate> days, List<String> features, List<Integer> uses) {
        if (days.isEmpty()) {
            return;
        }
        jdbc.update("""
                INSERT INTO feature_uses (day, feature, uses)
                SELECT d, f, u FROM unnest(CAST(? AS date[]), CAST(? AS text[]), CAST(? AS integer[])) AS t(d, f, u)
                ON CONFLICT (day, feature) DO UPDATE SET uses = feature_uses.uses + EXCLUDED.uses
                """, statement -> {
                    var connection = statement.getConnection();
                    statement.setArray(1, connection.createArrayOf("date",
                            days.stream().map(Date::valueOf).toArray()));
                    statement.setArray(2, connection.createArrayOf("text", features.toArray()));
                    statement.setArray(3, connection.createArrayOf("integer", uses.toArray()));
                });
    }

    /** Una fetta delle aperture dei giorni prima di {@code before}, per la notte. */
    public int deleteOpensBefore(LocalDate before, int limit) {
        return jdbc.update("""
                DELETE FROM app_opens WHERE ctid IN (SELECT ctid FROM app_opens WHERE day < ? LIMIT ?)
                """, Date.valueOf(before), limit);
    }

    /** Una fetta dei contatori dei giorni prima di {@code before}, per la notte. */
    public int deleteUsesBefore(LocalDate before, int limit) {
        return jdbc.update("""
                DELETE FROM feature_uses WHERE ctid IN (SELECT ctid FROM feature_uses WHERE day < ? LIMIT ?)
                """, Date.valueOf(before), limit);
    }

    // ---------- la pagina «App» ----------

    /** Una funzione con una tabella sua: quante volte nel periodo, e quante persone diverse. */
    public record FeatureCount(String feature, long uses, long people) {
    }

    /**
     * Le funzioni che lasciano una riga con l'atleta, contate dalle loro tabelle: {@code COUNT(*)} e
     * {@code COUNT(DISTINCT user_id)} dal momento dato. Una query sola, un ramo per funzione; le chiavi sono quelle di
     * {@code AppUsageReport.Feature}. I rami che una funzione non ha nel periodo non tornano.
     *
     * <p>La domanda al coach è un messaggio dell'atleta in chat; il pasto in foto o a parole è la fonte del pasto salvato;
     * l'allenamento avviato una seduta del tracker o dal vivo, quello a mano un'attività scritta a mano; la scheda in foto
     * una lettura pagata del registro delle chiamate ({@code photo:gym-scan}, {@code photo:blocks-scan}), che si tiene
     * novanta giorni come il periodo più lungo della pagina.
     */
    public List<FeatureCount> featuresSince(Instant since, String[] adminEmails) {
        java.sql.Timestamp from = java.sql.Timestamp.from(since);
        return jdbc.query("""
                SELECT feature, count(*) AS uses, count(DISTINCT user_id) AS people FROM (
                    SELECT 'COACH_QUESTION' AS feature, user_id FROM chat_messages
                     WHERE role = 'USER' AND created_at >= ?
                    UNION ALL
                    SELECT CASE source WHEN 'PHOTO' THEN 'MEAL_PHOTO' ELSE 'MEAL_WORDS' END, user_id FROM nutrition_entries
                     WHERE source IN ('PHOTO', 'TEXT') AND created_at >= ?
                    UNION ALL
                    SELECT 'WORKOUT_STARTED', user_id FROM workout_sessions WHERE started_at >= ?
                    UNION ALL
                    SELECT 'WORKOUT_BY_HAND', user_id FROM activities WHERE source = 'MANUAL' AND created_at >= ?
                    UNION ALL
                    SELECT 'CHECK_UP', user_id FROM daily_check_ins WHERE created_at >= ?
                    UNION ALL
                    SELECT 'WEIGHT', user_id FROM weight_entries WHERE created_at >= ?
                    UNION ALL
                    SELECT 'CARD_CREATED', user_id FROM training_plans WHERE created_at >= ?
                    UNION ALL
                    SELECT 'CARD_PHOTO', user_id FROM ai_calls
                     WHERE feature IN ('photo:gym-scan', 'photo:blocks-scan', 'unread:gym-scan', 'unread:blocks-scan') AND created_at >= ?
                    UNION ALL
                    SELECT 'LAB_OR_REPORT', user_id FROM lab_reports WHERE created_at >= ?
                    UNION ALL
                    SELECT 'LAB_OR_REPORT', user_id FROM medical_reports WHERE created_at >= ?
                    UNION ALL
                    SELECT 'PLAN_CREATED', user_id FROM macro_cycles WHERE created_at >= ?
                    UNION ALL
                    SELECT 'DIET_PLAN', user_id FROM diet_plans WHERE created_at >= ?
                ) AS used
                WHERE user_id NOT IN (SELECT id FROM users WHERE lower(email) = ANY(CAST(? AS text[])) AND account_status = 'ACTIVE')
                GROUP BY feature
                """, (rs, n) -> new FeatureCount(rs.getString("feature"), rs.getLong("uses"), rs.getLong("people")),
                from, from, from, from, from, from, from, from, from, from, from, from, adminEmails);
    }

    /** Le cifre di «Iniziate e finite» che stanno nelle tabelle degli atleti, contate senza chi. */
    public record StartedAndFinished(long workoutsStarted, long workoutsClosed, long cardPhotos,
            long mealPhotos, long mealsFromPhotos, long plansSaved) {
    }

    /**
     * Gli allenamenti avviati e chiusi (le sedute, e quelle con la fine), le schede fotografate (le letture pagate), i
     * pasti fotografati (le stime pagate) e quelli salvati da una foto, i piani salvati. Una query sola.
     */
    public StartedAndFinished startedAndFinishedSince(Instant since, String[] adminEmails) {
        java.sql.Timestamp from = java.sql.Timestamp.from(since);
        return jdbc.queryForObject("""
                WITH admins AS (SELECT id FROM users WHERE lower(email) = ANY(CAST(? AS text[])) AND account_status = 'ACTIVE')
                SELECT (SELECT count(*) FROM workout_sessions WHERE started_at >= ?
                         AND user_id NOT IN (SELECT id FROM admins)) AS started,
                       (SELECT count(*) FROM workout_sessions WHERE started_at >= ? AND finished_at IS NOT NULL
                         AND user_id NOT IN (SELECT id FROM admins)) AS closed,
                       (SELECT count(*) FROM ai_calls
                         WHERE feature IN ('photo:gym-scan', 'photo:blocks-scan', 'unread:gym-scan', 'unread:blocks-scan') AND created_at >= ?
                         AND user_id NOT IN (SELECT id FROM admins)) AS card_photos,
                       (SELECT count(*) FROM ai_calls WHERE feature IN ('photo:meal-estimate', 'unread:meal-estimate') AND created_at >= ?
                         AND user_id NOT IN (SELECT id FROM admins)) AS meal_photos,
                       (SELECT count(*) FROM nutrition_entries WHERE source = 'PHOTO' AND created_at >= ?
                         AND user_id NOT IN (SELECT id FROM admins)) AS meals_saved,
                       (SELECT count(*) FROM macro_cycles WHERE created_at >= ?
                         AND user_id NOT IN (SELECT id FROM admins)) AS plans_saved
                """, (rs, n) -> new StartedAndFinished(rs.getLong("started"), rs.getLong("closed"),
                        rs.getLong("card_photos"), rs.getLong("meal_photos"), rs.getLong("meals_saved"),
                        rs.getLong("plans_saved")),
                adminEmails, from, from, from, from, from, from);
    }

    /** I contatori anonimi dal giorno dato, sommati per chiave: le chiavi che non hanno usi non tornano. */
    public Map<String, Long> usesSince(LocalDate since) {
        Map<String, Long> uses = new LinkedHashMap<>();
        jdbc.query("""
                SELECT feature, sum(uses) AS uses FROM feature_uses WHERE day >= ? GROUP BY feature
                """, rs -> {
                    uses.put(rs.getString("feature"), rs.getLong("uses"));
                }, Date.valueOf(since));
        return uses;
    }

    /** Uno stile e una palette, e quanti atleti attivi li hanno. */
    public record LookCount(String style, String accent, long athletes) {
    }

    /**
     * Gli atleti attivi del periodo - chi ha aperto l'app almeno una volta dal giorno dato - per stile e palette salvati.
     * La somma delle righe è il numero degli attivi.
     */
    public List<LookCount> looksOfTheActiveSince(LocalDate since, String[] adminEmails) {
        return jdbc.query("""
                SELECT u.preferred_style AS style, u.preferred_accent AS accent, count(*) AS athletes
                  FROM users u
                 WHERE u.id IN (SELECT o.user_id FROM app_opens o WHERE o.day >= ?)
                   AND NOT (lower(u.email) = ANY(CAST(? AS text[])) AND u.account_status = 'ACTIVE')
                 GROUP BY u.preferred_style, u.preferred_accent
                """, (rs, n) -> new LookCount(rs.getString("style"), rs.getString("accent"), rs.getLong("athletes")),
                Date.valueOf(since), adminEmails);
    }

    /** Gli iscritti di una settimana, e quanti sono tornati dopo 1, 7 e 30 giorni. */
    public record Returning(long enrolled, long afterOne, long afterSeven, long afterThirty) {
    }

    /**
     * Degli account nati fra {@code from} e {@code to} compresi (il giorno nel fuso dato), quanti hanno un'apertura
     * almeno 1, 7 e 30 giorni dopo il giorno in cui sono nati. «Tornato dopo 7 giorni» vuol dire un'apertura il settimo
     * giorno o dopo, non quel giorno esatto.
     */
    public Returning returningOf(LocalDate from, LocalDate to, String zone, String[] adminEmails) {
        return jdbc.queryForObject("""
                SELECT count(*) AS enrolled,
                       count(*) FILTER (WHERE last_day >= born + 1) AS after_one,
                       count(*) FILTER (WHERE last_day >= born + 7) AS after_seven,
                       count(*) FILTER (WHERE last_day >= born + 30) AS after_thirty
                  FROM (SELECT CAST(u.created_at AT TIME ZONE ? AS date) AS born,
                               (SELECT max(o.day) FROM app_opens o WHERE o.user_id = u.id) AS last_day
                          FROM users u
                         WHERE u.created_at >= CAST(CAST(? AS date) AS timestamp) AT TIME ZONE ?
                           AND u.created_at < CAST(CAST(? AS date) + 1 AS timestamp) AT TIME ZONE ?
                           AND NOT (lower(u.email) = ANY(CAST(? AS text[])) AND u.account_status = 'ACTIVE')) AS cohort
                """, (rs, n) -> new Returning(rs.getLong("enrolled"), rs.getLong("after_one"),
                        rs.getLong("after_seven"), rs.getLong("after_thirty")),
                zone, Date.valueOf(from), zone, Date.valueOf(to), zone, adminEmails);
    }
}
