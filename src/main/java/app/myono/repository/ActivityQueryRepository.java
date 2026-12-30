package app.myono.repository;

import app.myono.model.ActivityTime;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.ActivityFilter;
import app.myono.dto.ActivitySummary;
import app.myono.dto.BeatenRun;
import app.myono.model.Activity;
import app.myono.model.SportType;

/**
 * Read queries for activity lists and dashboard figures.
 *
 * <p>Separate from {@link ActivityRepository} (Spring Data, used for writes and single lookups)
 * because these are reporting queries: they select a handful of columns, aggregate, and never need
 * an entity. Running them through JPA would build objects only to discard them.
 *
 * <p>One write lives here too, because it is the other half of a read here: the calories and the load of the workouts that
 * were priced before their sport's name was read ({@link #namedByTheAthlete}, {@link #repriceNamed}), one statement over
 * arrays.
 *
 * <p><b>Every method takes a user id and every SQL statement filters on it.</b> That is not a
 * convention here, it is the thing standing between one athlete and another's medical data (spec
 * §7.6). Values are always bound as parameters — no SQL is ever assembled from user input.
 */
@Repository
public class ActivityQueryRepository {

    private final JdbcTemplate jdbc;

    public ActivityQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * The athlete's newest activities, at most {@code limit} of them.
     *
     * <p>Matches the {@code (user_id, start_time DESC)} index exactly, so PostgreSQL uses it for
     * both the filtering and the ordering and never sorts a result set in memory.
     *
     * <p>It was a page, with an offset that every caller passed as zero once the list screen went:
     * the history reads the two tables by itself (scan round 3).
     *
     * @param limit how many rows, already validated by the caller
     */
    public List<ActivitySummary> findNewest(UUID userId, ActivityFilter filter, int limit) {
        return find(userId, filter, limit, NEWEST_FIRST);
    }

    /**
     * One page of the athlete's activities, newest first: the workouts a follower pages through on a profile (13/12).
     * On the {@code (user_id, start_time DESC)} index like {@link #findNewest}.
     */
    public List<ActivitySummary> findNewestPage(UUID userId, int offset, int limit) {
        return jdbc.query("SELECT " + SUMMARY_COLUMNS + " FROM activities a WHERE user_id = ?" + NEWEST_FIRST + " OFFSET ?",
                this::mapSummary, userId, limit, offset);
    }

    /** One activity of the athlete, by its id, or empty when it is not theirs (18/12: the card a story shares). */
    public java.util.Optional<ActivitySummary> findOwned(UUID userId, UUID activityId) {
        return jdbc.query("SELECT " + SUMMARY_COLUMNS + " FROM activities a WHERE user_id = ? AND id = ?",
                this::mapSummary, userId, activityId).stream().findFirst();
    }

    /** A workout of the feed and the athlete who did it. */
    public record Owned(UUID owner, ActivitySummary activity) {
    }

    /*
     * Who the feed shows (14/12): an active athlete who is not the viewer, neither of the two blocked the other, and either
     * the viewer follows them or - in «Tutti» only - they do not keep their workouts from strangers. Decided here, in the
     * query, for every row: the page never sees a workout it may not show.
     */
    private static final String FEED = "SELECT a.user_id AS owner_id, " + ActivityQueryRepository.SUMMARY_COLUMNS + """
             FROM activities a
            WHERE a.start_time >= ? AND a.user_id <> ?
              AND EXISTS (SELECT 1 FROM users u WHERE u.id = a.user_id AND u.account_status = 'ACTIVE'
                            AND (EXISTS (SELECT 1 FROM follows f WHERE f.user_id = ? AND f.followed_id = u.id)
                                 OR (? AND NOT u.workouts_hidden)))
              AND NOT EXISTS (SELECT 1 FROM follow_blocks b
                               WHERE (b.user_id = ? AND b.blocked_id = a.user_id)
                                  OR (b.user_id = a.user_id AND b.blocked_id = ?))
            ORDER BY a.start_time DESC, a.id DESC LIMIT ? OFFSET ?""";

    /**
     * One page of the feed, newest first: the workouts since {@code since} of the people the viewer follows, and with
     * {@code everyone} of every athlete who shows theirs. On {@code idx_activities_start_time} (V290).
     */
    public List<Owned> feedPage(UUID viewer, boolean everyone, Instant since, int offset, int limit) {
        return jdbc.query(FEED, (rs, row) -> new Owned(rs.getObject("owner_id", UUID.class), mapSummary(rs, row)),
                Timestamp.from(since), viewer, viewer, everyone, viewer, viewer, limit, offset);
    }

    /**
     * The people the viewer follows who trained since {@code since}, the one who trained last first, with when: the faces
     * at the top of «Seguiti». One query, on the follows of the viewer and the index of each athlete's workouts.
     */
    public LinkedHashMap<UUID, Instant> followedWhoTrained(UUID viewer, Instant since, int most) {
        LinkedHashMap<UUID, Instant> last = new LinkedHashMap<>();
        jdbc.query("""
                SELECT f.followed_id, max(a.start_time) AS last_time
                  FROM follows f
                  JOIN activities a ON a.user_id = f.followed_id AND a.start_time >= ?
                 WHERE f.user_id = ?
                   AND EXISTS (SELECT 1 FROM users u WHERE u.id = f.followed_id AND u.account_status = 'ACTIVE')
                   AND NOT EXISTS (SELECT 1 FROM follow_blocks b
                                    WHERE (b.user_id = ? AND b.blocked_id = f.followed_id)
                                       OR (b.user_id = f.followed_id AND b.blocked_id = ?))
                 GROUP BY f.followed_id
                 ORDER BY last_time DESC, f.followed_id
                 LIMIT ?""", rs -> {
            last.put(rs.getObject("followed_id", UUID.class), rs.getTimestamp("last_time").toInstant());
        }, Timestamp.from(since), viewer, viewer, viewer, most);
        return last;
    }

    /**
     * The kilos lifted in each of several gym sessions, each read with the athlete who did it (the two lists side by side,
     * a session and its owner): the tonnage of a page of the feed or of a profile in one statement, with the rule of
     * {@code WorkoutSessionRepository.volumeLifted}.
     */
    public Map<UUID, java.math.BigDecimal> liftedIn(List<UUID> sessions, List<UUID> owners) {
        Map<UUID, java.math.BigDecimal> lifted = new HashMap<>();
        if (sessions.isEmpty()) {
            return lifted;
        }
        jdbc.query("""
                SELECT s.id, COALESCE(SUM(CAST(substring(l.reps from '^[0-9]{1,4}') AS integer) * l.weight_kg
                                         * CASE WHEN n.single_limb THEN 2 ELSE 1 END), 0) AS kg
                  FROM unnest(CAST(? AS uuid[]), CAST(? AS uuid[])) AS w(session_id, owner_id)
                  JOIN workout_sessions s ON s.id = w.session_id AND s.user_id = w.owner_id
                  LEFT JOIN workout_exercise_notes n ON n.session_id = s.id
                  LEFT JOIN workout_set_logs l ON l.exercise_note_id = n.id AND l.completed AND l.weight_kg IS NOT NULL
                                              AND l.reps ~ '^[0-9]{1,4}(-[0-9]{1,4})?$'
                 GROUP BY s.id""", rs -> {
            lifted.put(rs.getObject("id", UUID.class), rs.getBigDecimal("kg"));
        }, SqlArrays.uuids(sessions), SqlArrays.uuids(owners));
        return lifted;
    }

    /**
     * The two orders a list of workouts is read in, whole: each ends on the id, because two workouts
     * at the same instant (a watch and the phone, a manual entry) are a tie the database may break
     * differently on each query, and a limit falling between them keeps one or the other at random
     * (scan S-046).
     */
    private static final String NEWEST_FIRST = " ORDER BY start_time DESC, id DESC LIMIT ?";
    private static final String OLDEST_FIRST = " ORDER BY start_time ASC, id ASC LIMIT ?";

    /**
     * The athlete's oldest activities in the filter, at most {@code limit} of them: the first one
     * on record when the filter has no start.
     *
     * <p>For the coach's question that runs the other way - «com'era la cadenza quando ho iniziato
     * a correre?» (04/10). Every reader of workouts started from the newest, so the first runs were
     * out of reach of every one of them, and the coach answered that it had no access to the
     * figure. The same index, read backwards.
     */
    public List<ActivitySummary> findOldest(UUID userId, ActivityFilter filter, int limit) {
        return find(userId, filter, limit, OLDEST_FIRST);
    }

    /**
     * The athlete's newest activities that recorded something beyond distance and time: a heart rate,
     * a cadence, a power or a climb. At most {@code limit}, newest first.
     *
     * <p>Luca, 04/10, three questions in a row to the chat: the cadence came back as a pace in minutes
     * per kilometre, the maximum power and the average heart rate as «non ho accesso». The newest
     * sessions were runs entered with distance and time only, and the run of 15 July with 162 steps,
     * 346 W and 165 bpm was further back than anything the prompt listed one by one. These are the
     * workouts that answer «qual è la mia cadenza», whatever came after them.
     */
    public List<ActivitySummary> findNewestMeasured(UUID userId, int limit) {
        return jdbc.query("SELECT " + SUMMARY_COLUMNS + """
                 FROM activities a
                WHERE user_id = ?
                  AND (avg_hr > 0 OR max_hr > 0 OR avg_cadence > 0 OR avg_power_w > 0 OR max_power_w > 0
                       OR elevation_gain_m >= 1)
                """ + NEWEST_FIRST, this::mapSummary, userId, limit);
    }

    /**
     * The athlete's activities on some days, in their zone, oldest first: the runs a race of each of
     * those days could be (04/10, «la gara e la corsa dello stesso giorno: bisogna che siano collegate»).
     *
     * <p>One query for every race a page draws, a range on the index per day - a page of races is ten
     * days at most - and a limit as a guard against an importer gone mad, not as the window.
     */
    public List<ActivitySummary> findOnDays(UUID userId, java.util.Collection<java.time.LocalDate> days,
            ZoneId zone, int limit) {
        if (days == null || days.isEmpty()) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder("SELECT " + SUMMARY_COLUMNS + " FROM activities a WHERE user_id = ? AND (");
        List<Object> params = new ArrayList<>();
        params.add(userId);
        String or = "";
        for (java.time.LocalDate day : new java.util.TreeSet<>(days)) {
            sql.append(or).append("(start_time >= ? AND start_time < ?)");
            params.add(Timestamp.from(day.atStartOfDay(zone).toInstant()));
            params.add(Timestamp.from(day.plusDays(1).atStartOfDay(zone).toInstant()));
            or = " OR ";
        }
        sql.append(")").append(OLDEST_FIRST);
        params.add(limit);
        return jdbc.query(sql.toString(), this::mapSummary, params.toArray());
    }

    private List<ActivitySummary> find(UUID userId, ActivityFilter filter, int limit, String order) {
        StringBuilder sql = new StringBuilder(
                "SELECT " + SUMMARY_COLUMNS + " FROM activities a WHERE user_id = ?\n");
        List<Object> params = new ArrayList<>();
        params.add(userId);
        appendFilters(sql, params, filter);

        // One of the two constants above, never anything a caller wrote.
        sql.append(order);
        params.add(limit);

        return jdbc.query(sql.toString(), this::mapSummary, params.toArray());
    }

    /**
     * Sum of training load over a recent window, used for the acute:chronic ratio (RF-09).
     *
     * @param days how far back to look from now
     * @return the total, or 0 when there is nothing recorded
     */
    public double trainingLoadOverLastDays(UUID userId, int days) {
        Double total = jdbc.queryForObject("""
                SELECT COALESCE(sum(training_load), 0)
                FROM activities
                WHERE user_id = ? AND start_time >= now() - make_interval(days => ?)
                """, Double.class, userId, days);
        return total != null ? total : 0.0;
    }

    /**
     * Gli allenamenti «Altro» a cui l'atleta ha dato il nome - scritti a mano o fatti dal vivo, come
     * {@code NamedSports.namedByTheAthlete}, e che nessun dispositivo ha osservato ({@link #MEASURED_BY_A_DEVICE}) -, per
     * ricalcolarne calorie e carico quando la lettura del nome arriva (15/11).
     * Chi chiama guarda il titolo con la regola dei nomi, che è in Java ({@code NamedSports.keyOf}: «MOTOCROSS 🏍» è
     * «motocross»), e scrive con {@link #repriceNamed}. Al più {@link #NAMED_READ}, i più recenti: il tetto è una difesa
     * contro un conto senza fine, non la finestra - un nome si legge il giorno in cui si scrive la prima volta.
     */
    public List<Named> namedByTheAthlete(UUID userId) {
        return jdbc.query("""
                SELECT a.id, a.title, COALESCE(NULLIF(a.moving_time_s, 0), a.duration_s) AS seconds
                  FROM activities a
                 WHERE a.user_id = ? AND upper(a.sport_type) = 'OTHER' AND a.source IN ('MANUAL', 'IN_APP')
                   AND a.title IS NOT NULL
                   AND NOT """ + " " + MEASURED_BY_A_DEVICE + " " + """
                 ORDER BY a.start_time DESC, a.id DESC
                 LIMIT ?
                """, (rs, row) -> new Named(rs.getObject("id", UUID.class), rs.getString("title"),
                        rs.getObject("seconds", Integer.class)), userId, NAMED_READ);
    }

    /** Il tetto di {@link #namedByTheAthlete}. */
    static final int NAMED_READ = 500;

    /**
     * Se un dispositivo ha portato le sue calorie all'allenamento {@code a} (27/11): la regola di
     * {@code ActivityService.caloriesMeasured}, con le fonti di {@code ActivityService.NOT_A_DEVICE} ripetute qui perché una
     * query è una costante; {@code TheMeasuredRuleIsOneTest} le tiene uguali.
     */
    static final String DEVICE_KCAL = """
            EXISTS (SELECT 1 FROM activity_sources s
                     WHERE s.activity_id = a.id AND s.user_id = a.user_id
                       AND s.calories IS NOT NULL
                       AND s.provider NOT IN ('MANUAL', 'IN_APP', 'PHOTO'))""";

    /**
     * Se un dispositivo ha osservato l'allenamento {@code a}: un'osservazione che non è nostra, né scritta a mano né fatta
     * nell'app. Quando un orologio si unisce a una riga fatta qui la fonte della riga resta {@code IN_APP} o {@code MANUAL}
     * ({@code DuplicateWorkoutMerge}), ma calorie e carico sono suoi: il ricalcolo di un nome letto non li deve toccare
     * (revisione del 15/11). La stessa domanda di {@code ActivityService.measuredBySomething}, che tiene fuori anche la foto:
     * qui la foto conta come un dispositivo, perché i numeri di uno screen dell'orologio non sono una stima da rifare.
     */
    static final String MEASURED_BY_A_DEVICE = """
            EXISTS (SELECT 1 FROM activity_sources m
                     WHERE m.user_id = a.user_id AND m.activity_id = a.id AND m.provider NOT IN ('MANUAL', 'IN_APP'))""";

    /**
     * Un allenamento «Altro» con il nome che gli ha dato l'atleta.
     *
     * @param seconds il tempo in movimento, o la durata: quello su cui l'allenamento a mano e quello dal vivo contano
     *                calorie e carico ({@code ManualEffort})
     */
    public record Named(UUID id, String title, Integer seconds) {
    }

    /**
     * Le calorie e il carico nuovi di un allenamento; null dove non si possono dire, e lì resta quello che c'era.
     *
     * @param load il carico, già alla scala della colonna (un decimale)
     */
    public record Priced(Integer kcal, java.math.BigDecimal load) {
    }

    /**
     * Scrive le calorie e il carico di questi allenamenti dell'atleta, in un'istruzione sola, e solo dove l'allenamento è
     * ancora un «Altro» scritto dall'atleta e nessun dispositivo l'ha osservato ({@link #MEASURED_BY_A_DEVICE}): uno a cui
     * si è unito un orologio tiene i numeri dell'orologio, anche se la riga resta {@code IN_APP} o {@code MANUAL}.
     *
     * <p><b>Anche nella sua osservazione</b> ({@code activity_sources}, la riga {@code MANUAL} o {@code IN_APP} accanto a
     * lui): un allenamento si ricostruisce dalle fonti che restano quando se ne toglie una ({@code ActivityService}), e
     * con i numeri nuovi solo sulla riga di {@code activities} una registrazione dal vivo tornerebbe al ripiego al primo
     * orologio tolto. Una riga a mano che non ha ancora un'osservazione la prende alla prima fusione, con i numeri che ha.
     *
     * @return quanti allenamenti sono stati scritti
     */
    public int repriceNamed(UUID userId, Map<UUID, Priced> priced) {
        if (priced.isEmpty()) {
            return 0;
        }
        List<UUID> ids = new ArrayList<>(priced.keySet());
        Integer written = jdbc.query("""
                WITH v AS (
                    SELECT * FROM unnest(CAST(? AS uuid[]), CAST(? AS integer[]), CAST(? AS numeric[]))
                           AS v(id, kcal, load)
                ), repriced AS (
                    UPDATE activities a
                       SET calories = COALESCE(v.kcal, a.calories), training_load = COALESCE(v.load, a.training_load)
                      FROM v
                     WHERE a.user_id = ? AND a.id = v.id
                       AND upper(a.sport_type) = 'OTHER' AND a.source IN ('MANUAL', 'IN_APP')
                       AND NOT """ + " " + MEASURED_BY_A_DEVICE + " " + """
                    RETURNING a.id, a.calories, a.training_load
                ), observed AS (
                    UPDATE activity_sources s
                       SET calories = r.calories, training_load = r.training_load
                      FROM repriced r
                     WHERE s.user_id = ? AND s.activity_id = r.id AND s.provider IN ('MANUAL', 'IN_APP')
                    RETURNING s.id
                )
                SELECT CAST(count(*) AS integer) AS n FROM repriced
                """, statement -> {
            var con = statement.getConnection();
            statement.setArray(1, con.createArrayOf("uuid", ids.toArray()));
            statement.setArray(2, con.createArrayOf("integer", ids.stream().map(id -> priced.get(id).kcal()).toArray()));
            statement.setArray(3, con.createArrayOf("numeric", ids.stream().map(id -> priced.get(id).load()).toArray()));
            statement.setObject(4, userId);
            statement.setObject(5, userId);
        }, rs -> rs.next() ? rs.getInt("n") : 0);
        return written == null ? 0 : written;
    }

    /**
     * Everything trained since a given instant, reduced to what the energy tile needs.
     *
     * <p>For the expenditure tile, which is asked for "today" — and today begins at the athlete's
     * own midnight, so the caller passes the instant rather than this method assuming one.
     *
     * <p>A query rather than a sum over the recent-activities list, which is what the dashboard used
     * to do. That list is capped at a handful of rows for the card that draws it, so a fourth
     * workout in a day was silently not counted, and after a few days of not training the figure
     * sometimes came from activities that were no longer today's at all. Both faults look identical
     * from the outside: a number that will not move.
     *
     * <p>Rows rather than a {@code sum()}, because a null calorie figure is not a zero. An imported
     * workout can arrive with no calories at all, and summing in SQL counted such an athlete's
     * entire training week as costing nothing. The caller estimates what the provider left out —
     * see {@link app.myono.service.DailyEnergyService}. There are only ever a handful of rows in a
     * day, which is what makes reading them affordable.
     *
     * @param until the end of the day, left out: tomorrow for a day still running
     * @return one row per workout, in no particular order
     */
    public List<TrainedEnergy> energyBetween(UUID userId, Instant since, Instant until) {
        // from_phone (20/10): l'allenamento è arrivato anche dal telefono (Apple Salute, Health Connect), da solo o unito a
        // un'altra fonte. Le sue calorie sono allora già nel totale del giorno che il telefono somma, e non si aggiungono.
        return jdbc.query("""
                SELECT a.sport_type, a.duration_s, a.moving_time_s, a.calories, a.source,
                       a.distance_m, a.elevation_gain_m,
                       (a.source IN ('HEALTHKIT', 'HEALTH_CONNECT')
                        OR EXISTS (SELECT 1 FROM activity_sources s
                                   WHERE s.activity_id = a.id AND s.user_id = a.user_id
                                     AND s.provider IN ('HEALTHKIT', 'HEALTH_CONNECT'))) AS from_phone,
                       """ + DEVICE_KCAL + """
                 AS device_kcal
                FROM activities a
                WHERE a.user_id = ? AND a.start_time >= ? AND a.start_time < ?
                """,
                (rs, row) -> new TrainedEnergy(
                        SportType.normalize(rs.getString("sport_type")),
                        firstPositive(rs.getObject("moving_time_s", Integer.class),
                                rs.getObject("duration_s", Integer.class)),
                        rs.getObject("calories", Integer.class),
                        rs.getString("source"),
                        decimal(rs, "distance_m"),
                        decimal(rs, "elevation_gain_m"),
                        rs.getBoolean("from_phone"),
                        rs.getBoolean("device_kcal")),
                userId, java.sql.Timestamp.from(since), java.sql.Timestamp.from(until));
    }

    /**
     * One workout, as the energy tile sees it.
     *
     * @param sport           what was done, for the MET when there is no measured figure
     * @param durationSeconds moving time where the provider recorded one, elapsed otherwise
     * @param providerKcal    the figure stored for this workout, or null when there is none
     * @param source          where the row came from, which decides whether that figure was
     *                        measured by anything
     * @param distanceMeters  the distance, for pricing a run or a walk by the road it covered
     * @param elevationGainMeters the climb, which that same equation charges for
     * @param fromPhone       whether it also arrived from the phone (Apple Health, Health Connect): its calories are then
     *                        already inside the phone's total of the day (20/10)
     * @param deviceKcal      whether a device among its sources brought calories (27/11): a session done here and joined
     *                        by the watch carries the watch's figure, which the merge writes over our estimate
     */
    public record TrainedEnergy(SportType sport, Integer durationSeconds, Integer providerKcal,
            String source, Double distanceMeters, Double elevationGainMeters, boolean fromPhone, boolean deviceKcal) {

        /** Senza sapere se un dispositivo ha portato calorie: quelle di una riga che non viene da qui sono sue. */
        public TrainedEnergy(SportType sport, Integer durationSeconds, Integer providerKcal, String source,
                Double distanceMeters, Double elevationGainMeters, boolean fromPhone) {
            this(sport, durationSeconds, providerKcal, source, distanceMeters, elevationGainMeters, fromPhone, false);
        }

        /** Senza sapere se è arrivato dal telefono: un allenamento che non c'è arrivato. */
        public TrainedEnergy(SportType sport, Integer durationSeconds, Integer providerKcal, String source,
                Double distanceMeters, Double elevationGainMeters) {
            this(sport, durationSeconds, providerKcal, source, distanceMeters, elevationGainMeters, false);
        }

        /**
         * Whether this figure was measured by something other than us.
         *
         * <p>The source has to be part of the answer. A workout tracked in the application stores a
         * calorie figure too — our own MET estimate, written when the session is saved — so "there
         * is a number in the column" was reading as "a device measured it", and a day of nothing but
         * gym sessions was presented as measured without the estimate marker. The stored figure is
         * only somebody else's when somebody else produced it.
         *
         * <p>The same holds for a workout written by hand: {@code ManualActivityService} works its
         * calories out from what was typed, against the athlete's own metabolism. It is an estimate
         * like the tracker's, and it lost the «Stima» marker because only IN_APP was named here
         * (scan S-068).
         *
         * <p><b>Unless a device joined it</b> (27/11, Davide, «ha incasinato la lettura delle calorie attive»): the gym
         * done here with «Esegui» and recorded by the Garmin keeps IN_APP as its source, and the merge writes the watch's
         * calories over our estimate ({@code DuplicateWorkoutMerge}). Read as an estimate, it arrived from the phone and
         * was not measured, so it counted neither on top of the phone's day nor as its floor: the day's active calories
         * fell from 384 to the phone's 184 when the watch's session arrived.
         */
        public boolean isMeasured() {
            return providerKcal != null
                    && (deviceKcal
                        || !app.myono.model.Activity.SOURCE_IN_APP.equals(source)
                            && !app.myono.model.Activity.SOURCE_MANUAL.equals(source));
        }
    }

    /**
     * Una colonna NUMERIC come Double, o null.
     *
     * <p>Non {@code rs.getObject(col, Double.class)}: il driver di PostgreSQL non converte NUMERIC
     * in Double per quella strada e solleva "conversion to class java.lang.Double from numeric not
     * supported" - cioe' la home in errore per chiunque avesse un allenamento oggi. Le prove non lo
     * vedevano perche' il repository era un mock; lo vede TheEnergyQueryReadsNumericIT, su un
     * database vero.
     */
    static Double decimal(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        java.math.BigDecimal value = rs.getBigDecimal(column);
        return value == null ? null : value.doubleValue();
    }

    /** Moving time when there is one, elapsed time otherwise; null when neither is usable. */
    private static Integer firstPositive(Integer preferred, Integer fallback) {
        if (preferred != null && preferred > 0) {
            return preferred;
        }
        return fallback != null && fallback > 0 ? fallback : null;
    }

    /**
     * Weekly distance totals for the bar chart on the dashboard.
     *
     * <p>Grouped in the database rather than in Java: returning 8 rows instead of every activity
     * of the last two months keeps this cheap no matter how much the athlete trains.
     *
     * <p>Weeks begin on the athlete's Monday, not on UTC's. {@code date_trunc('week', ...)} truncates
     * in the database session's zone, which is UTC — so between midnight and 02:00 Rome time on a
     * Monday, UTC is still Sunday and this reported the previous week. Two hours a week during which
     * the chart, and every percentage taken from it, disagreed with the "this week" tile beside it
     * (which has always used the athlete's zone). Reported at 01:15 on a Monday: the tile said 0%
     * and the coach quoted 34%.
     *
     * <p>The zone is a bind parameter rather than interpolated. It comes from the athlete's profile,
     * which is ultimately something a browser told us, and {@code AT TIME ZONE} takes a parameter
     * perfectly well — there is no reason for a value of that provenance to reach a statement as
     * text.
     *
     * <p>Every week in the window comes back, including the ones with no training in them. They used
     * to be absent, which made the chart lie by omission: five bars side by side read as five
     * consecutive weeks, and the labels 22/06, 06/07, 13/07 skip a fortnight between them. A
     * progression drawn that way looks steeper than it was. The weeks are generated first and the
     * training joined onto them, so a quiet week is a bar at zero and says so.
     *
     * <p>The distance counts only the sports the athlete set a kilometre target for. Reported: 14 km
     * of running and a 1.5 km walk shown as 16 km against a 12 km running goal. A walk is training
     * and belongs in the session count and the duration - it is not part of a running target, and
     * counting it there makes the one figure the card exists for wrong. With no target declared
     * nothing is filtered, because the fallback basis is the athlete's own median distance and
     * narrowing what feeds it would move the yardstick along with the measurement - nothing but the
     * kilometres of a sport the app does not recognise (15/11), in the bars and in the median alike.
     *
     * @param zone the athlete's own zone, which decides where each week starts and ends
     * @param countedSports sport ids whose distance counts towards the target; empty means all
     * @return one row per week in the window, oldest first, including weeks with nothing in them
     */
    public List<WeeklyVolume> weeklyVolumes(UUID userId, int weeks, ZoneId zone, List<String> countedSports) {
        String athleteZone = zone.getId();
        // null, not an empty array: the filter below is written to be skipped entirely when there
        // is nothing to filter by, and an empty array would match no sport at all - every bar zero.
        String[] sports = countedSports == null || countedSports.isEmpty()
                ? null : countedSports.toArray(String[]::new);

        return jdbc.query("""
                WITH week_series AS (
                    SELECT generate_series(
                             date_trunc('week', now() AT TIME ZONE ?) - make_interval(weeks => ?),
                             date_trunc('week', now() AT TIME ZONE ?),
                             interval '1 week') AS week_local
                )
                SELECT (w.week_local AT TIME ZONE ?) AS week_start,
                       -- The casts are load-bearing. Written as "? IS NULL" the driver sends an
                       -- untyped null, Postgres has nothing to infer a type from, and the whole
                       -- statement is rejected: "could not determine data type of parameter $5".
                       -- It only happened when the array *was* null - that is, for an athlete who
                       -- has declared no kilometre target - so it never showed up until a new
                       -- account opened its dashboard, and then the page was a 500.
                       COALESCE(sum(a.distance_m)
                                FILTER (WHERE ?::text[] IS NULL
                                        OR a.sport_type = ANY(?::text[])), 0) AS meters,
                       count(a.id)                    AS sessions,
                       -- One row per week and sport, summed by week in Java (15/11): whether a sport's
                       -- kilometres are volume at all is SportType.normalize's rule, and it is not one SQL
                       -- can say - see below.
                       a.sport_type                   AS sport_type
                FROM week_series w
                LEFT JOIN activities a
                       ON a.user_id = ?
                      -- A lower bound the (user_id, start_time) index can use: the equality below is
                      -- on an expression no index has, and alone it read every workout the athlete
                      -- ever did, twice per summary (scan S-043). Two weeks of slack for the zone and
                      -- the clock change; the equality still decides which week a row is in.
                      AND a.start_time >= now() - make_interval(weeks => CAST(? AS integer) + 2)
                      AND date_trunc('week', a.start_time AT TIME ZONE ?) = w.week_local
                GROUP BY w.week_local, a.sport_type
                ORDER BY w.week_local
                """,
                rs -> {
                    // The kilometres of a sport the app does not recognise are not training volume (15/11). Live, an
                    // «Altro» can carry the kilometres of the GPS; and Luca, the same day: «Escludi gli sport importati
                    // dal volume settimanale se l'app non lo riconosce» - a ski tour or a sail from a watch arrives
                    // under the provider's own name, which normalize reads as OTHER. Their sessions still count; their
                    // kilometres are read on the workout itself. With a kilometre target the filter above already
                    // keeps only the sports chosen.
                    java.util.Map<Instant, double[]> byWeek = new java.util.LinkedHashMap<>();
                    while (rs.next()) {
                        double[] week = byWeek.computeIfAbsent(rs.getTimestamp("week_start").toInstant(),
                                start -> new double[2]);
                        String sport = rs.getString("sport_type");
                        if (sports != null || (sport != null && SportType.normalize(sport) != SportType.OTHER)) {
                            week[0] += rs.getDouble("meters");
                        }
                        week[1] += rs.getInt("sessions");
                    }
                    List<WeeklyVolume> volumes = new java.util.ArrayList<>();
                    byWeek.forEach((start, week) -> volumes.add(new WeeklyVolume(start, week[0], (int) week[1])));
                    return volumes;
                },
                athleteZone, weeks, athleteZone, athleteZone, sports, sports, userId, weeks,
                athleteZone);
    }

    /**
     * The same weeks, split by discipline: one row per week per sport asked for.
     *
     * <p>What the weekly chart drew a bar per discipline from; since 03/10 the legend reads only the sport
     * of each row (the chart left the home on 28/09, and its figures with it). The grid is built first -
     * every week crossed with every sport - and the training joined onto it, so a discipline the
     * athlete did nothing in that week is a row of zeros rather than a gap. Same reason the weekly
     * series is generated: a missing row and a zero look identical in a list and completely
     * different in a chart.
     *
     * <p>One statement rather than one per discipline. Two sports over nine weeks is eighteen rows;
     * as eighteen queries it would be eighteen network round trips on a page that has a 300 ms
     * budget.
     *
     * @param sports the disciplines to report, in any order; an empty list returns nothing, which is
     *     correct - there is no chart to draw for an athlete who has declared no discipline
     */
    public List<SportWeek> weeklyVolumesBySport(
            UUID userId, int weeks, ZoneId zone, List<String> sports) {

        if (sports == null || sports.isEmpty()) {
            return List.of();
        }
        String athleteZone = zone.getId();
        String[] wanted = sports.toArray(String[]::new);

        return jdbc.query("""
                WITH week_series AS (
                    SELECT generate_series(
                             date_trunc('week', now() AT TIME ZONE ?) - make_interval(weeks => ?),
                             date_trunc('week', now() AT TIME ZONE ?),
                             interval '1 week') AS week_local
                ), grid AS (
                    SELECT w.week_local, s.sport
                    FROM week_series w CROSS JOIN unnest(?) AS s(sport)
                )
                SELECT (g.week_local AT TIME ZONE ?) AS week_start,
                       g.sport                        AS sport_type,
                       COALESCE(sum(a.distance_m), 0) AS meters,
                       count(a.id)                    AS sessions,
                       count(DISTINCT (a.start_time AT TIME ZONE ?)::date) AS days
                FROM grid g
                LEFT JOIN activities a
                       ON a.user_id = ? AND a.sport_type = g.sport
                      -- The same lower bound as weeklyVolumes, for the same reason (S-043).
                      AND a.start_time >= now() - make_interval(weeks => CAST(? AS integer) + 2)
                      AND date_trunc('week', a.start_time AT TIME ZONE ?) = g.week_local
                GROUP BY g.week_local, g.sport
                ORDER BY g.week_local, g.sport
                """,
                (rs, row) -> new SportWeek(
                        rs.getTimestamp("week_start").toInstant(),
                        rs.getString("sport_type"),
                        rs.getDouble("meters"),
                        rs.getInt("sessions"),
                        rs.getInt("days")),
                athleteZone, weeks, athleteZone, wanted, athleteZone, athleteZone, userId, weeks, athleteZone);
    }

    /**
     * One discipline's totals over a period: sessions, metres, the pace of the whole period and the
     * mean heart rate. The pace is time over distance, not a mean of paces, so a long run weighs
     * what it lasted.
     *
     * <p>And since 04/10 every other figure the workout page charts, for the coach asked about a period
     * of any length (Luca: <i>«se lo user specifica un lasso di tempo bene specifico (da a) o (negli
     * ultimi x mesi) (un anno fa) la ricerca si deve adattare»</i>): the moving time, the highest heart
     * rate, the mean cadence as stored (per leg on foot), the mean and highest power, the climb. Each
     * one null when no workout of the period recorded it.
     */
    public record SportPeriod(String sportType, int sessions, double distanceMeters,
            Double paceSecondsPerKm, Integer avgHeartRate, Long movingSeconds, Integer maxHeartRate,
            Double avgCadence, Integer avgPowerWatts, Integer maxPowerWatts, Double climbMeters) {
    }

    /**
     * Every workout between two instants, one row per discipline - for the coach's «am I improving?».
     *
     * <p>The tool used to sum the first page of the list in Java: twenty rows, so a period with more
     * workouts than that was cut short, and one pace averaged over every discipline, walks included.
     * Asked about a month of faster running with walks added, the coach read «pace 47% worse, same
     * distance» (scan round 3, C-2). Here the database counts all of them, by discipline, between
     * instants that do not overlap: {@code >= from} and {@code < to}.
     */
    public List<SportPeriod> periodBySport(UUID userId, Instant from, Instant to) {
        return jdbc.query("""
                SELECT sport_type,
                       count(*) AS sessions,
                       COALESCE(sum(distance_m), 0) AS distance_m,
                       sum(COALESCE(moving_time_s, duration_s))
                           FILTER (WHERE distance_m > 0 AND COALESCE(moving_time_s, duration_s) > 0)
                         * 1000.0
                         / NULLIF(sum(distance_m)
                           FILTER (WHERE distance_m > 0 AND COALESCE(moving_time_s, duration_s) > 0), 0)
                           AS pace_s_km,
                       round(avg(avg_hr)) AS avg_hr,
                       sum(COALESCE(moving_time_s, duration_s))
                           FILTER (WHERE COALESCE(moving_time_s, duration_s) > 0) AS moving_s,
                       max(max_hr) FILTER (WHERE max_hr > 0) AS max_hr,
                       avg(avg_cadence) FILTER (WHERE avg_cadence > 0) AS avg_cadence,
                       round(avg(avg_power_w) FILTER (WHERE avg_power_w > 0)) AS avg_power_w,
                       max(max_power_w) FILTER (WHERE max_power_w > 0) AS max_power_w,
                       sum(elevation_gain_m) FILTER (WHERE elevation_gain_m > 0) AS climb_m
                  FROM activities
                 WHERE user_id = ? AND start_time >= ? AND start_time < ?
                 GROUP BY sport_type
                 ORDER BY sport_type
                """, (rs, row) -> {
                    Double hr = decimal(rs, "avg_hr");
                    Double pace = decimal(rs, "pace_s_km");
                    Double power = decimal(rs, "avg_power_w");
                    long moving = rs.getLong("moving_s");
                    Long movingSeconds = rs.wasNull() ? null : moving;
                    return new SportPeriod(rs.getString("sport_type"), rs.getInt("sessions"),
                            decimal(rs, "distance_m"),
                            pace == null ? null : Math.round(pace * 10) / 10.0,
                            hr == null ? null : hr.intValue(),
                            movingSeconds,
                            nullableInt(rs, "max_hr"),
                            decimal(rs, "avg_cadence"),
                            power == null ? null : power.intValue(),
                            nullableInt(rs, "max_power_w"),
                            decimal(rs, "climb_m"));
                }, userId, java.sql.Timestamp.from(from), java.sql.Timestamp.from(to));
    }

    /**
     * One discipline's totals in one week.
     *
     * @param sessions the rows, which the bar prints as «2 ×»
     * @param days     the athlete's days with at least one of them, which is what a target in
     *                 sessions counts - «più allenamenti dello stesso tipo in un giorno contano come
     *                 uno» - and what the week's percentage beside it already counted (scan, giro 3,
     *                 S-167)
     */
    public record SportWeek(Instant weekStart, String sportType, double distanceMeters,
            int sessions, int days) {
    }

    /** A single week's totals. */
    public record WeeklyVolume(Instant weekStart, double distanceMeters, int sessions) {
    }

    /**
     * The last runs that came with a cadence, newest first.
     *
     * <p>Reported from production: the coach kept telling the athlete his cadence was at the lower
     * limit, when the recent runs had been well inside the range — <i>"continua a parlarmi di cadenza
     * media bassa ma negli ultimi allenamenti era molto meglio, deve verificare a OGNI allenamento
     * TUTTI i dati disponibili e adeguarsi"</i>. It was reading a note somebody had written months
     * before, because no cadence figure was ever put in front of it; the only cure for a coach
     * quoting an old reading is a current one beside it.
     *
     * <p>Runs only, and only those with a cadence. A run without one is a row the coach can say
     * nothing about, and cycling cadence is a different quantity measured at the crank.
     *
     * <p>Distance and duration come too, because stride length is the other half of the pair that
     * matters and it is arithmetic over these three — no column holds it.
     */
    public List<RunningForm> recentRunningForm(UUID userId, int sessions) {
        return jdbc.query("""
                SELECT start_time, avg_cadence, distance_m, """ + " " + ActivityTime.SQL + " " + """
                 AS duration_s
                FROM activities
                WHERE user_id = ? AND sport_type = ? AND avg_cadence IS NOT NULL AND avg_cadence > 0
                ORDER BY start_time DESC
                LIMIT ?
                """,
                (rs, row) -> new RunningForm(
                        rs.getTimestamp("start_time").toInstant(),
                        rs.getInt("avg_cadence"),
                        nullableDouble(rs, "distance_m"),
                        nullableInt(rs, "duration_s")),
                userId, SportType.RUNNING.id(), sessions);
    }

    /**
     * One run's form, as the device stored it.
     *
     * @param avgCadence <b>per leg</b>, which is how a Garmin FIT session records it.
     *     Doubling it is {@code app.myono.service.RunningForm}'s job and must happen before any of
     *     this reaches a prompt, or the coach reads 88 where the athlete ran 176
     */
    public record RunningForm(Instant startedAt, int avgCadence, Double distanceMeters,
            Integer durationSeconds) {
    }

    /**
     * Each discipline's month, in the figures the workout page charts: pace, heart rate, cadence,
     * power and the climb, from {@code from} to now, months in the athlete's zone.
     *
     * <p>For the six months the coach reads month by month (Luca, 04/10: <i>«deve valere per tutti i
     * dati presenti nei grafici»</i>). Until then a month said how many sessions and how many
     * kilometres, and nothing about how they were run: «com'era la mia cadenza a maggio?» had no
     * answer anywhere in the prompt.
     *
     * <p>Counted by the database, one row per month and discipline whatever the number of workouts.
     * Each average leaves out the workouts that did not record that figure - a run without a heart
     * rate monitor is not a heart rate of zero - and the pace is the time over the distance of the
     * workouts that have both, as {@link #periodBySport} counts it. The cadence is as stored, per
     * leg for the sports on foot: {@code Cadence} reads it.
     *
     * <p>The month is grouped by its output name: the zone is a parameter, and a parameter written
     * twice is two expressions to PostgreSQL, which then refuses the query.
     */
    public List<MonthFigures> monthlyFigures(UUID userId, Instant from, ZoneId zone) {
        return jdbc.query("""
                SELECT to_char(start_time AT TIME ZONE ?, 'YYYY-MM') AS month,
                       sport_type,
                       sum(COALESCE(moving_time_s, duration_s))
                           FILTER (WHERE distance_m > 0 AND COALESCE(moving_time_s, duration_s) > 0)
                         * 1000.0
                         / NULLIF(sum(distance_m)
                           FILTER (WHERE distance_m > 0 AND COALESCE(moving_time_s, duration_s) > 0), 0)
                           AS pace_s_km,
                       round(avg(avg_hr) FILTER (WHERE avg_hr > 0)) AS avg_hr,
                       max(max_hr) FILTER (WHERE max_hr > 0) AS max_hr,
                       avg(avg_cadence) FILTER (WHERE avg_cadence > 0) AS avg_cadence,
                       round(avg(avg_power_w) FILTER (WHERE avg_power_w > 0)) AS avg_power_w,
                       sum(elevation_gain_m) FILTER (WHERE elevation_gain_m > 0) AS climb_m
                  FROM activities
                 WHERE user_id = ? AND start_time >= ?
                 GROUP BY month, sport_type
                 ORDER BY month, sport_type
                """, (rs, row) -> {
                    Double hr = decimal(rs, "avg_hr");
                    Double maxHr = nullableDouble(rs, "max_hr");
                    Double power = decimal(rs, "avg_power_w");
                    return new MonthFigures(java.time.YearMonth.parse(rs.getString("month")),
                            rs.getString("sport_type"),
                            decimal(rs, "pace_s_km"),
                            hr == null ? null : hr.intValue(),
                            maxHr == null ? null : maxHr.intValue(),
                            decimal(rs, "avg_cadence"),
                            power == null ? null : power.intValue(),
                            decimal(rs, "climb_m"));
                }, zone.getId(), userId, Timestamp.from(from));
    }

    /**
     * One discipline's month in the figures the charts show; every one of them null when no workout
     * of the month recorded it.
     *
     * @param avgCadence the mean of the stored cadences: <b>per leg</b> for the sports on foot
     * @param climbMeters the metres climbed in the month, summed
     */
    public record MonthFigures(java.time.YearMonth month, String sportType, Double paceSecondsPerKm,
            Integer avgHeartRate, Integer maxHeartRate, Double avgCadence, Integer avgPowerWatts,
            Double climbMeters) {
    }

    /**
     * The first workout on record of each discipline: the answer to «quando ho iniziato a correre?».
     *
     * <p>The six months begin six months ago, not when the athlete began, and the coach asked
     * «when did I start running» would otherwise read the oldest month of the block as the start
     * (04/10). One row per discipline, counted by the database over the athlete's index; "on
     * record" because a runner who joined last spring may have run for years before.
     */
    public List<FirstOnRecord> firstOnRecord(UUID userId) {
        return jdbc.query("""
                SELECT sport_type, min(start_time) AS first_start
                  FROM activities
                 WHERE user_id = ?
                 GROUP BY sport_type
                 ORDER BY first_start
                """, (rs, row) -> new FirstOnRecord(rs.getString("sport_type"),
                        rs.getTimestamp("first_start").toInstant()), userId);
    }

    /** The first workout of one discipline, as the activities table holds it. */
    public record FirstOnRecord(String sportType, Instant startedAt) {
    }

    /**
     * The athlete's best time at each classic distance, as activity id to distance id.
     *
     * <p>Four buckets, with a tolerance either side, because nobody's watch stops at exactly 10.00 km:
     * 5k, 10k, half and marathon. An activity in a bucket is a personal best when no other activity of
     * the same sport in the same bucket was faster.
     *
     * <p>Two rules keep the badge honest, and both are in the SQL rather than in a comment:
     *
     * <ul>
     *   <li><b>partitioned by sport.</b> The fastest 10 km of the athlete's life on a bicycle is not
     *       their 10 km running record. Mixing them would hand a cyclist a running PB they never ran;
     *   <li><b>at least two attempts.</b> With one 10 km run in the account, that run is trivially the
     *       best one and calling it a record means nothing. A record is something you beat.
     * </ul>
     *
     * <p>Ordered by duration then id, so the tie between two identical times resolves the same way on
     * every read rather than moving the badge between two rows at random.
     *
     * <p>Total time, not moving time: it is the figure the history list already prints beside the
     * distance, and a badge that disagreed with the number next to it would be worse than no badge.
     * Moving time is also null for most imported activities.
     *
     * <p>One statement over the whole account rather than a query per row. An athlete with a thousand
     * activities has at most four records, and the window functions do the counting in the database.
     *
     * <p><b>The bands start at 99% of the distance, never below it</b> (scan S-076). They used to
     * start at 94%, so 4.75 km in 21:50 was the 5 km record against a real 5.0 km in 22:30: a
     * shorter run beats a real distance simply by being shorter. One per cent below is a watch
     * measuring a real race a little short; the room above stays, because running further only
     * makes a time slower. The three queries that bucket distances share these numbers.
     */
    public Map<UUID, String> personalBests(UUID userId) {
        Map<UUID, String> bests = new LinkedHashMap<>();
        jdbc.query("""
                WITH bucketed AS (
                    SELECT a.id, a.sport_type, """ + " " + ActivityTime.SQL_A + " " + """
                     AS duration_s,
                           CASE WHEN a.distance_m BETWEEN 4950  AND 5500  THEN '5k'
                                WHEN a.distance_m BETWEEN 9900  AND 10900 THEN '10k'
                                WHEN a.distance_m BETWEEN 20890 AND 22000 THEN 'half'
                                WHEN a.distance_m BETWEEN 41770 AND 43500 THEN 'marathon'
                           END AS bucket
                      FROM activities a
                     WHERE a.user_id = ?
                       AND a.distance_m IS NOT NULL
                       AND """ + " " + ActivityTime.SQL_A + " " + """
                        > 0
                ), ranked AS (
                    SELECT id, bucket,
                           row_number() OVER (
                               PARTITION BY sport_type, bucket ORDER BY duration_s, id) AS place,
                           count(*) OVER (PARTITION BY sport_type, bucket) AS attempts
                      FROM bucketed
                     WHERE bucket IS NOT NULL
                )
                SELECT id, bucket FROM ranked WHERE place = 1 AND attempts >= 2
                """,
                rs -> {
                    bests.put(rs.getObject("id", UUID.class), rs.getString("bucket"));
                },
                userId);
        return bests;
    }

    /**
     * Le tre medie di come si corre (V163) di alcuni allenamenti dell'atleta, in una query sola: solo quelli che ne
     * hanno almeno una. Per le righe che il coach legge (15/10): le misure c'erano dal 14/10, e lo strumento diceva al
     * modello che nessuna fonte le portava.
     */
    public Map<UUID, app.myono.dto.RunningForm> runningForms(UUID userId, java.util.Collection<UUID> activityIds) {
        if (activityIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, app.myono.dto.RunningForm> forms = new HashMap<>();
        jdbc.query("""
                    SELECT id, avg_vertical_oscillation_mm, avg_vertical_ratio, avg_ground_contact_ms
                      FROM activities
                     WHERE user_id = ? AND id = ANY (?)
                       AND (avg_vertical_oscillation_mm IS NOT NULL OR avg_vertical_ratio IS NOT NULL
                            OR avg_ground_contact_ms IS NOT NULL)
                    """, statement -> {
            var connection = statement.getConnection();
            statement.setObject(1, userId);
            statement.setArray(2, connection.createArrayOf("uuid", activityIds.toArray()));
        }, rs -> {
            forms.put(rs.getObject("id", UUID.class), new app.myono.dto.RunningForm(
                    rs.getBigDecimal("avg_vertical_oscillation_mm"), rs.getBigDecimal("avg_vertical_ratio"),
                    rs.getObject("avg_ground_contact_ms", Integer.class)));
        });
        return forms;
    }

    /**
     * I record: il miglior tempo su ogni distanza canonica, e il giorno in cui e' stato fatto.
     *
     * <p><b>Calcolati, non copiati.</b> Non c'e' nessuna tabella dei record da tenere in pari con
     * gli allenamenti: una seconda copia diverge, e il giorno che diverge nessuno sa quale delle
     * due ha ragione. Qui si legge quello che c'e' gia'.
     *
     * <p><b>Due sorgenti, e l'ordine fra loro conta.</b> Gli allenamenti li registra l'orologio; i
     * risultati li dichiara l'atleta, ed e' il tempo ufficiale di una gara - che non coincide quasi
     * mai con quello che segna il GPS, perche' il chip parte quando si taglia il tappeto e
     * l'orologio quando si preme il tasto. Quando su una distanza ci sono tutti e due, vince il
     * piu' basso, e la riga dice da dove viene: un record che non lo dice e' un record che qualcuno
     * contestera' guardando l'orologio.
     *
     * <p><b>Dei risultati, solo le corse</b>, come degli allenamenti. La disciplina di un risultato
     * e' quella della data segnata, copiata quando lo si registra (V99); una gara di cui l'atleta
     * non l'ha detta conta come corsa, come contava prima (scan S-144). Una disciplina corretta
     * sulla data dopo aver registrato il risultato non arriva fin qui: resta quella copiata.
     *
     * <p><b>Una query, e il conto lo fa il database.</b> Le finestre contano dentro a PostgreSQL su
     * due indici che esistono gia' - {@code (user_id, start_time)} e {@code (user_id,
     * happened_on)} - e tornano al massimo quattro righe. Uno stream su mille allenamenti per
     * trovarne quattro e' la forma che questo progetto ha scritto come primo errore da non fare.
     *
     * <p><b>Il giorno e' quello dell'atleta.</b> Era {@code AT TIME ZONE 'UTC'}: un 10 km corso
     * all'una di notte a Roma era un record del giorno prima (scan S-045). Il fuso arriva come
     * parametro, come nelle altre query di questa classe.
     */
    public List<app.myono.dto.PersonalRecord> records(UUID userId, java.time.ZoneId zone) {
        return jdbc.query("""
                WITH every_effort AS (
                    SELECT a.duration_s, a.distance_m,
                           (a.start_time AT TIME ZONE ?)::date AS on_day,
                           -- Un allenamento scritto a mano non e' «rilevato» (scan, giro 3, S-170). E nemmeno una corsa dal
                           -- vivo con i km del tapis roulant scritti a mano (lotto 1b, 10/10): lo dice la seduta dietro
                           -- all'allenamento, finche' l'allenamento ha i suoi km - un orologio che si unisce porta i suoi,
                           -- e il record torna rilevato senza una copia del segno da tenere allineata.
                           CASE WHEN a.source = 'MANUAL' OR EXISTS (
                                    SELECT 1 FROM workout_sessions typed
                                     WHERE typed.user_id = a.user_id AND typed.distance_typed
                                       AND typed.distance_m = a.distance_m
                                       AND typed.id::text = """ + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                                       )
                                THEN ? ELSE ? END AS origin
                      FROM activities a
                     WHERE a.user_id = ?
                       AND a.sport_type = 'RUNNING'
                       AND a.distance_m IS NOT NULL
                       AND a.duration_s > 0
                    UNION ALL
                    SELECT r.duration_s, r.distance_m, r.happened_on, ?
                      FROM athlete_results r
                     WHERE r.user_id = ?
                       AND r.distance_m IS NOT NULL
                       AND r.duration_s > 0
                       -- Solo una corsa, o una gara di cui l'atleta non ha detto la disciplina: una
                       -- cronometro in bici di 10 km era il record dei 10 km (scan S-144).
                       AND (r.sport IS NULL OR r.sport = 'RUNNING')
                ), bucketed AS (
                    SELECT duration_s, on_day, origin,
                           CASE WHEN distance_m BETWEEN  990  AND 1100  THEN '1k'
                                WHEN distance_m BETWEEN 4950  AND 5500  THEN '5k'
                                WHEN distance_m BETWEEN 9900  AND 10900 THEN '10k'
                                WHEN distance_m BETWEEN 20890 AND 22000 THEN 'half'
                                WHEN distance_m BETWEEN 41770 AND 43500 THEN 'marathon'
                           END AS bucket
                      FROM every_effort
                ), ranked AS (
                    SELECT bucket, duration_s, on_day, origin,
                           row_number() OVER (
                               PARTITION BY bucket ORDER BY duration_s, on_day) AS place
                      FROM bucketed
                     WHERE bucket IS NOT NULL
                )
                SELECT bucket, duration_s, on_day, origin
                  FROM ranked WHERE place = 1
                 ORDER BY CASE bucket WHEN '1k' THEN 1 WHEN '5k' THEN 2 WHEN '10k' THEN 3
                                      WHEN 'half' THEN 4 ELSE 5 END
                """,
                (rs, row) -> new app.myono.dto.PersonalRecord(
                        rs.getString("bucket"),
                        rs.getInt("duration_s"),
                        rs.getObject("on_day", java.time.LocalDate.class),
                        rs.getString("origin")),
                zone.getId(), app.myono.dto.PersonalRecord.MANUAL, app.myono.dto.PersonalRecord.DETECTED,
                userId, app.myono.dto.PersonalRecord.RACE, userId);
    }

    /**
     * The lines of {@link #records} as they stood the day before {@code to}, where the time was run from {@code from} on
     * and beats an earlier one (27/12); at most five, shortest distance first. The time beaten is the best before
     * {@code from}, or of the first day ever: a first attempt beats nothing.
     */
    public List<BeatenRun> runsBeaten(UUID userId, ZoneId zone, java.time.LocalDate from, java.time.LocalDate to) {
        java.sql.Date firstDay = java.sql.Date.valueOf(from);
        return jdbc.query("""
                WITH every_effort AS (
                    SELECT a.duration_s, a.distance_m,
                           (a.start_time AT TIME ZONE ?)::date AS on_day,
                           CASE WHEN a.source = 'MANUAL' OR EXISTS (
                                    SELECT 1 FROM workout_sessions typed
                                     WHERE typed.user_id = a.user_id AND typed.distance_typed
                                       AND typed.distance_m = a.distance_m
                                       AND typed.id::text = """ + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                                       )
                                THEN ? ELSE ? END AS origin
                      FROM activities a
                     WHERE a.user_id = ?
                       AND a.start_time < ?
                       AND a.sport_type = 'RUNNING'
                       AND a.distance_m IS NOT NULL
                       AND a.duration_s > 0
                    UNION ALL
                    SELECT r.duration_s, r.distance_m, r.happened_on, ?
                      FROM athlete_results r
                     WHERE r.user_id = ?
                       AND r.happened_on < ?
                       AND r.distance_m IS NOT NULL
                       AND r.duration_s > 0
                       AND (r.sport IS NULL OR r.sport = 'RUNNING')
                ), bucketed AS (
                    SELECT duration_s, on_day, origin,
                           CASE WHEN distance_m BETWEEN  990  AND 1100  THEN '1k'
                                WHEN distance_m BETWEEN 4950  AND 5500  THEN '5k'
                                WHEN distance_m BETWEEN 9900  AND 10900 THEN '10k'
                                WHEN distance_m BETWEEN 20890 AND 22000 THEN 'half'
                                WHEN distance_m BETWEEN 41770 AND 43500 THEN 'marathon'
                           END AS bucket
                      FROM every_effort
                ), ranked AS (
                    SELECT bucket, duration_s, on_day, origin,
                           first_value(duration_s) OVER (
                               PARTITION BY bucket ORDER BY on_day, duration_s) AS first_s,
                           min(duration_s) FILTER (WHERE on_day < ?) OVER (PARTITION BY bucket) AS before_s,
                           row_number() OVER (
                               PARTITION BY bucket ORDER BY duration_s, on_day) AS place
                      FROM bucketed
                     WHERE bucket IS NOT NULL
                )
                SELECT bucket, duration_s, on_day, origin, COALESCE(before_s, first_s) AS was_s
                  FROM ranked
                 WHERE place = 1 AND on_day >= ? AND duration_s < COALESCE(before_s, first_s)
                 ORDER BY CASE bucket WHEN '1k' THEN 1 WHEN '5k' THEN 2 WHEN '10k' THEN 3
                                      WHEN 'half' THEN 4 ELSE 5 END
                """,
                (rs, row) -> new BeatenRun(
                        new app.myono.dto.PersonalRecord(
                                rs.getString("bucket"),
                                rs.getInt("duration_s"),
                                rs.getObject("on_day", java.time.LocalDate.class),
                                rs.getString("origin")),
                        rs.getInt("was_s")),
                zone.getId(), app.myono.dto.PersonalRecord.MANUAL, app.myono.dto.PersonalRecord.DETECTED,
                userId, Timestamp.from(to.atStartOfDay(zone).toInstant()),
                app.myono.dto.PersonalRecord.RACE, userId, java.sql.Date.valueOf(to), firstDay, firstDay);
    }

    /**
     * Il giorno del primo allenamento registrato, o null se non ce n'e' nessuno.
     *
     * <p>E' l'eta' di allenamento <em>osservabile</em>, ed e' bene che il nome lo dica: non e' da
     * quanto questa persona si allena, e' da quanto questa applicazione la vede. Chi importa tre
     * anni di storico ha un'eta' osservata di tre anni; chi comincia oggi ne ha zero anche se corre
     * dal liceo. La differenza conta, e il prompt la dichiara invece di lasciarla intendere.
     */
    public java.time.Instant firstTrainingDay(UUID userId) {
        return jdbc.query("SELECT min(start_time) AS first_on FROM activities WHERE user_id = ?",
                (java.sql.ResultSet rs) -> {
                    if (!rs.next()) {
                        return null;
                    }
                    java.sql.Timestamp when = rs.getTimestamp("first_on");
                    return when == null ? null : when.toInstant();
                }, userId);
    }

    /**
     * La progressione su ogni distanza classica: la prima volta, la migliore, l'ultima.
     *
     * <p><b>Il difetto che chiude.</b> Il coach non aveva niente contro cui misurare un risultato.
     * {@link #personalBests} sa qual e' il migliore e accende una coccarda, ma un migliore da solo
     * non e' una progressione: non dice di quanto e' migliorato ne' in quanto tempo, che sono le due
     * cose da cui si capisce se un tempo e' notevole per questa persona.
     *
     * <p>Gli stessi intervalli di {@link #personalBests}, e non per comodita': una distanza che qui
     * conta come 5 km e li' no darebbe due verita' sullo stesso allenamento, e l'atleta le vede tutte
     * e due sulla stessa schermata. Se un giorno cambiano, cambiano insieme.
     *
     * <p>Partizionata per disciplina, per la stessa ragione della coccarda: il miglior 10 km della
     * vita in bici non e' un record di corsa.
     *
     * <p><b>E i tempi di gara dichiarati</b>, con la regola di {@link #records}: i record davano
     * 42:00 sui 10 km, questa 43:30, e il coach commentava un migliore che non lo era (scan S-169).
     *
     * <p>Una interrogazione sola sull'intero account. Le aggregazioni ordinate fanno il lavoro nel
     * database: {@code array_agg(... ORDER BY ...)} prende il primo e l'ultimo per data e il piu'
     * veloce per durata, senza tre passaggi separati sulle stesse righe.
     */
    public List<app.myono.dto.DistanceProgress> distanceProgress(UUID userId, java.time.ZoneId zone) {
        List<app.myono.dto.DistanceProgress> rows = new ArrayList<>();
        jdbc.query("""
                WITH every_effort AS (
                    SELECT a.sport_type, """ + " " + ActivityTime.SQL_A + " " + """
                     AS duration_s, a.start_time, a.id, a.distance_m
                      FROM activities a
                     WHERE a.user_id = ?
                       AND a.distance_m IS NOT NULL
                       AND """ + " " + ActivityTime.SQL_A + " " + """
                        > 0
                    UNION ALL
                    -- I tempi di gara dichiarati, come in records(): solo una corsa, o una gara
                    -- senza disciplina (S-144). Il giorno diventa la mezzanotte dell'atleta, cosi'
                    -- torna lo stesso giorno quando si rilegge nel suo fuso (scan S-169).
                    SELECT 'RUNNING', r.duration_s, r.happened_on::timestamp AT TIME ZONE ?, r.id,
                           r.distance_m
                      FROM athlete_results r
                     WHERE r.user_id = ?
                       AND r.distance_m IS NOT NULL
                       AND r.duration_s > 0
                       AND (r.sport IS NULL OR r.sport = 'RUNNING')
                ), bucketed AS (
                    SELECT sport_type, duration_s, start_time, id,
                           CASE WHEN distance_m BETWEEN 4950  AND 5500  THEN '5k'
                                WHEN distance_m BETWEEN 9900  AND 10900 THEN '10k'
                                WHEN distance_m BETWEEN 20890 AND 22000 THEN 'half'
                                WHEN distance_m BETWEEN 41770 AND 43500 THEN 'marathon'
                           END AS bucket
                      FROM every_effort
                )
                SELECT sport_type, bucket,
                       count(*)::int                                        AS attempts,
                       (array_agg(start_time ORDER BY start_time))[1]       AS first_on,
                       (array_agg(duration_s ORDER BY start_time))[1]::int  AS first_s,
                       (array_agg(start_time ORDER BY duration_s, id))[1]   AS best_on,
                       min(duration_s)::int                                 AS best_s,
                       (array_agg(start_time ORDER BY start_time DESC))[1]  AS latest_on,
                       (array_agg(duration_s ORDER BY start_time DESC))[1]::int AS latest_s
                  FROM bucketed
                 WHERE bucket IS NOT NULL
                 GROUP BY sport_type, bucket
                """,
                (java.sql.ResultSet rs) -> {
                    rows.add(new app.myono.dto.DistanceProgress(
                            rs.getString("bucket"),
                            rs.getString("sport_type"),
                            rs.getInt("attempts"),
                            // Il giorno dell'atleta, non quello della JVM: toLocalDateTime() leggeva
                            // il fuso del contenitore, e questa riga finisce nel prompt (S-045).
                            rs.getTimestamp("first_on").toInstant().atZone(zone).toLocalDate(),
                            rs.getInt("first_s"),
                            rs.getTimestamp("best_on").toInstant().atZone(zone).toLocalDate(),
                            rs.getInt("best_s"),
                            rs.getTimestamp("latest_on").toInstant().atZone(zone).toLocalDate(),
                            rs.getInt("latest_s")));
                }, userId, zone.getId(), userId);
        return rows;
    }

    /**
     * Every workout since a cutoff, newest first, capped.
     *
     * <p>For the last-session card, which groups by the day trained rather than by sport: the
     * athlete asked to see the last day they trained and, behind one control, the day before it.
     * Which rows fall on which day is a question about their own time zone, so the grouping happens
     * in Java where the zone is known — see LastSessionsService.
     *
     * <p>It replaces a DISTINCT ON (sport_type) query that returned the newest workout in each
     * discipline. That answered a different question, and the card that asked it drew a heading per
     * sport where the athlete wanted a day.
     *
     * <p>One pass over the {@code (user_id, start_time DESC)} index. The cap is a guard rather than
     * a page size: two days of training is a handful of rows, and the limit only matters for an
     * athlete who logged dozens in one day.
     *
     * @param since the oldest start time worth reading, so a card about this week does not scan a
     *              year of history
     * @param limit the most rows to return, newest first
     */
    public List<ActivitySummary> since(UUID userId, Instant since, int limit) {
        // Newlines around the column list, spelled out. A text block strips the trailing space from
        // every line, so "SELECT " + the columns runs together as "SELECTid, start_time, ..." and
        // the columns run into the FROM at the other end. Neither is a compile error; the first
        // thing that says so is Postgres, at runtime, on the athlete's dashboard.
        return jdbc.query("SELECT\n" + SUMMARY_COLUMNS + "\n" + """
                FROM activities a
                WHERE user_id = ? AND start_time >= ?
                ORDER BY start_time DESC
                LIMIT ?
                """,
                this::mapSummary,
                userId, java.sql.Timestamp.from(since), limit);
    }

    /** Appends optional filters as bound parameters. */
    private void appendFilters(StringBuilder sql, List<Object> params, ActivityFilter filter) {
        if (filter == null) {
            return;
        }
        if (filter.sportType() != null && !filter.sportType().isBlank()) {
            sql.append(" AND sport_type = ?");
            params.add(filter.sportType());
        }
        // The athlete's days, not Greenwich's: at midnight UTC a run at half past midnight in Rome
        // was the day before (scan, giro 3, S-165). UTC only when a caller gives no zone.
        java.time.ZoneId zone = filter.zone() == null ? ZoneOffset.UTC : filter.zone();
        if (filter.from() != null) {
            sql.append(" AND start_time >= ?");
            params.add(java.sql.Timestamp.from(filter.from().atStartOfDay(zone).toInstant()));
        }
        if (filter.to() != null) {
            // Inclusive of the whole end day, which is what a person means by "up to the 14th".
            sql.append(" AND start_time < ?");
            params.add(java.sql.Timestamp.from(filter.to().plusDays(1).atStartOfDay(zone).toInstant()));
        }
    }

    /**
     * Il nome scritto dall'atleta per un «Altro» (15/11): il titolo della riga quando è sua - scritta a mano o fatta dal
     * vivo -, o quello della sua osservazione {@code MANUAL} o {@code IN_APP} quando un orologio arrivato prima ha tenuto la
     * fonte della riga (e il titolo della riga, se l'osservazione non ne ha uno: la seduta dell'app decide il nome quando si
     * unisce, {@code DuplicateWorkoutMerge}). Null per ogni altro sport e per un'attività solo importata. La ricerca
     * nell'osservazione la fa solo un «Altro» con una fonte non nostra, sull'indice per allenamento.
     */
    private static final String OWN_NAME = """
            CASE WHEN upper(a.sport_type) = 'OTHER' THEN
                CASE WHEN a.source IN ('MANUAL', 'IN_APP') THEN a.title
                     ELSE (SELECT COALESCE(o.title, a.title) FROM activity_sources o
                            WHERE o.user_id = a.user_id AND o.activity_id = a.id AND o.provider IN ('MANUAL', 'IN_APP')
                            ORDER BY o.observed_at LIMIT 1)
                END
            END""";

    /**
     * Il telefono che ha visto l'allenamento {@code a}, e la marca dell'app che l'ha registrato: «HEALTHKIT:garmin»,
     * «HEALTH_CONNECT:» senza marca, o null (05/12, la targhetta «Myono+Garmin», {@link ActivitySummary#sourceKey}).
     * Cercato solo per una riga dell'app o del telefono, sull'indice per allenamento delle osservazioni; la prima
     * osservazione del telefono, come {@code OWN_NAME}.
     */
    private static final String PHONE_SEEN = """
            CASE WHEN a.source IN ('IN_APP', 'HEALTHKIT', 'HEALTH_CONNECT') THEN
                (SELECT p.provider || ':' || COALESCE(p.device_brand, '') FROM activity_sources p
                  WHERE p.user_id = a.user_id AND p.activity_id = a.id AND p.provider IN ('HEALTHKIT', 'HEALTH_CONNECT')
                  ORDER BY p.observed_at LIMIT 1)
            END""";

    /**
     * The columns {@link #mapSummary} reads, in one place because two queries feed it.
     *
     * <p>They did not share this, and the consequence reached production. A column was added to the
     * summary, to the mapper and to the paged query, and the dashboard's own query went on selecting
     * the old list. The mapper then asked a result set for a column that was not in it, which is not
     * a compile error, not a unit-test failure
     * (every test here mocks this interface) and not a startup failure. It is one page throwing at
     * runtime, in front of the athlete.
     *
     * <p>Sharing the list makes the next column one edit instead of two, and makes forgetting the
     * second one impossible rather than merely unlikely.
     */
    private static final String SUMMARY_COLUMNS = """
            id, start_time, sport_type, title, """ + ActivityTime.SQL + """
             AS duration_s, distance_m,
            avg_pace_s_km, avg_hr, max_hr, training_load, avg_cadence, avg_power_w,
            calories, source, effectiveness, max_power_w, elevation_gain_m,
            """ + ActivitySourceRepository.SESSION_BEHIND_A + " AS in_app_session, " + OWN_NAME + " AS own_name, "
            + PHONE_SEEN + " AS phone_seen";


    private ActivitySummary mapSummary(ResultSet rs, int rowNum) throws SQLException {
        String source = rs.getString("source");
        // «HEALTHKIT:garmin»: il telefono, e la marca dopo i due punti (vuota quando non l'ha riconosciuta).
        String phone = rs.getString("phone_seen");
        int colon = phone == null ? -1 : phone.indexOf(':');
        String phoneProvider = colon < 0 ? null : phone.substring(0, colon);
        String phoneBrand = colon < 0 || colon == phone.length() - 1 ? null : phone.substring(colon + 1);
        return new ActivitySummary(
                rs.getObject("id", UUID.class),
                rs.getTimestamp("start_time").toInstant(),
                rs.getString("sport_type"),
                rs.getString("title"),
                nullableInt(rs, "duration_s"),
                nullableDouble(rs, "distance_m"),
                nullableDouble(rs, "avg_pace_s_km"),
                nullableInt(rs, "avg_hr"),
                nullableInt(rs, "max_hr"),
                nullableDouble(rs, "training_load"),
                nullableInt(rs, "avg_cadence"),
                nullableInt(rs, "avg_power_w"),
                nullableInt(rs, "calories"),
                source,
                ActivitySourceRepository.asSessionId(rs.getString("in_app_session")).orElse(null),
                gradeOf(rs.getString("effectiveness")),
                nullableInt(rs, "max_power_w"),
                nullableDouble(rs, "elevation_gain_m"),
                rs.getString("own_name"),
                phoneProvider,
                phoneBrand);
    }

    /**
     * The coach's grade, as the column stores it: the enum's own name, or null.
     *
     * <p>An unrecognised value yields null rather than an exception, like the session id below. A
     * grade that stopped being one of ours is a missing badge, not a broken history page.
     */
    private static app.myono.model.WorkoutEffectiveness gradeOf(String stored) {
        if (stored == null) {
            return null;
        }
        try {
            return app.myono.model.WorkoutEffectiveness.valueOf(stored);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /** {@code getInt} turns SQL NULL into 0, which would look like a real measurement. */
    private Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }
}
