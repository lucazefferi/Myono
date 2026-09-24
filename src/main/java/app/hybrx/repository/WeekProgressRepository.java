package app.hybrx.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.hybrx.model.SportType;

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
     * Distance, and the days trained, per sport since a given instant.
     *
     * <p>The instant is the athlete's own Monday, passed in rather than worked out here: the week
     * begins where they live, and a UTC week would move the boundary by an hour or two and start
     * counting Sunday night's run as next week's.
     *
     * <p><b>Days, not rows.</b> It counted rows and the athlete rejected the answer: <i>"più
     * allenamenti dello stesso tipo in un giorno contano come uno ma non devono fondersi"</i>. Two
     * runs on the Tuesday made a week of running on two days read as three sessions of three, so the
     * card stopped asking for the run that was still owed. A target written as "three runs a week"
     * means three days with a run in them; how many times a watch was started is a different fact
     * and not the one being compared.
     *
     * <p><b>A day at a time, and unioned here.</b> The grouping is by the provider's own word for the
     * sport, and {@link SportType#normalize} can land two of those on the same value - "Run" and
     * "TrailRun" are both running. Adding their day counts would make one Tuesday into two, so the
     * days themselves come back and are put into a set. Counting in SQL would have been shorter and
     * would have reintroduced the bug it is here to fix, one level up.
     *
     * <p>Grouped in the database. An athlete with a heavy month has a few dozen rows in a week and
     * reading them all to add up two numbers would be a query that gets slower the more somebody
     * trains, which is the wrong direction for a card about training.
     *
     * @param zone the athlete's own zone: "the same day" is their midnight, and an evening run in
     *     Italy already belongs to the day before in UTC
     */
    public Map<SportType, WeekTotals> since(UUID userId, Instant weekStart, ZoneId zone) {
        Map<SportType, Set<LocalDate>> daysBySport = new EnumMap<>(SportType.class);
        Map<SportType, Double> metersBySport = new EnumMap<>(SportType.class);
        jdbc.query("""
                SELECT sport_type,
                       (start_time AT TIME ZONE ?)::date AS trained_on,
                       COALESCE(sum(distance_m), 0)      AS meters
                FROM activities
                WHERE user_id = ? AND start_time >= ?
                GROUP BY sport_type, trained_on
                """,
                (java.sql.ResultSet rs) -> {
                    SportType sport = SportType.normalize(rs.getString("sport_type"));
                    daysBySport.computeIfAbsent(sport, any -> new java.util.HashSet<>())
                            .add(rs.getDate("trained_on").toLocalDate());
                    metersBySport.merge(sport, rs.getDouble("meters"), Double::sum);
                }, zone.getId(), userId, java.sql.Timestamp.from(weekStart));

        addTickedByHand(userId, weekStart, zone, daysBySport);

        Map<SportType, WeekTotals> bySport = new EnumMap<>(SportType.class);
        daysBySport.forEach((sport, days) ->
                bySport.put(sport, new WeekTotals(days.size(),
                        metersBySport.getOrDefault(sport, 0.0))));
        return bySport;
    }

    /**
     * E le sedute programmate chiuse ({@code DONE}), che prima non contavano.
     *
     * <p><b>Oggi aggiunge di rado qualcosa.</b> E' nato per le sedute spuntate a mano dall'agenda,
     * e la spunta a mano non esiste piu': una seduta diventa {@code DONE} solo quando un
     * allenamento dello stesso giorno e della stessa disciplina la chiude ({@code
     * PlannedSessionService.onWorkoutRecorded}), e quell'allenamento e' gia' nel conto di {@code
     * activities}. Le giornate sono un insieme, quindi il doppione non conta due volte. I paragrafi
     * qui sotto raccontano il caso per cui e' nato.
     *
     * <p><b>Il difetto.</b> <i>"Non mi mancano due sedute di camminata, al massimo solo una."</i> La
     * camminata era stata fatta e spuntata sull'agenda, ma la settimana la contava ancora da fare,
     * perche' questo conto leggeva solo {@code activities} - cioe' soltanto quello che arriva da un
     * orologio o che l'atleta inserisce come attivita'. Una seduta programmata e spuntata e' un
     * allenamento fatto, dichiarato da chi l'ha fatto, e non contarla significa chiedergli una cosa
     * che ha gia' fatto.
     *
     * <p><b>Niente doppi conteggi, e non per fortuna.</b> Le giornate sono un insieme di date, non
     * una somma: se un'attivita' e una seduta spuntata cadono sullo stesso giorno per la stessa
     * disciplina, quel giorno c'era gia' e resta uno. E' la stessa proprieta' per cui questo metodo
     * conta giornate e non righe - <i>"piu' allenamenti dello stesso tipo in un giorno contano come
     * uno"</i> - estesa a una seconda sorgente.
     *
     * <p><b>Giornate si', chilometri no,</b> e non e' una dimenticanza. Una seduta spuntata a mano
     * non porta nessuna distanza: {@code actual_km} non e' una colonna di questa tabella, e' quello
     * che l'attivita' che ha chiuso la seduta ci mette dentro quando c'e'. Di una camminata spuntata
     * e basta sappiamo che e' stata fatta e non quanto e' stata lunga, quindi il conto delle sedute
     * si corregge e quello dei chilometri resta com'e'. Inventare una distanza per far quadrare un
     * bersaglio in chilometri sarebbe peggio del difetto.
     *
     * <p><b>E la settimana ha anche una fine.</b> Questa query era scritta con il solo estremo
     * inferiore, e una seduta della settimana PROSSIMA gia' spuntata avrebbe contato in questa. Non
     * e' mai successo perche' nessuno spunta in anticipo, ma e' la stessa forma dell'errore che ha
     * fatto leggere al coach le sedute di settimana prossima come dovute oggi: un elenco senza il
     * secondo estremo e' un elenco di cui bisogna ricordarsi a valle.
     *
     * <p>Ne seguiva una cosa da sapere: per una disciplina a chilometri - la corsa - spuntare la
     * seduta senza registrare l'attivita' chiudeva la giornata ma non i chilometri.
     */
    private void addTickedByHand(UUID userId, Instant weekStart, ZoneId zone,
            Map<SportType, Set<LocalDate>> daysBySport) {

        LocalDate from = weekStart.atZone(zone).toLocalDate();
        jdbc.query("""
                SELECT DISTINCT sport_type, planned_on
                FROM planned_sessions
                WHERE user_id = ? AND status = 'DONE'
                  AND planned_on >= ? AND planned_on < ?
                """,
                (java.sql.ResultSet rs) -> {
                    SportType sport = SportType.normalize(rs.getString("sport_type"));
                    daysBySport.computeIfAbsent(sport, any -> new java.util.HashSet<>())
                            .add(rs.getDate("planned_on").toLocalDate());
                }, userId, java.sql.Date.valueOf(from),
                java.sql.Date.valueOf(from.plusDays(7)));
    }

    /**
     * One sport's week so far.
     *
     * @param days on how many of the athlete's own days it was trained - not how many rows exist,
     *     which is the distinction this name is here to keep visible at every call site
     */
    public record WeekTotals(int days, double distanceMeters) {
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
                SELECT p.name, max(s.started_at) AS last_run
                FROM training_plans p
                LEFT JOIN workout_sessions s ON s.plan_id = p.id AND s.user_id = p.user_id
                WHERE p.user_id = ?
                -- Per id anche se l'id non esce: due schede con lo stesso nome restano due righe.
                GROUP BY p.id, p.name
                ORDER BY last_run ASC NULLS FIRST, p.id
                LIMIT ?
                """,
                (java.sql.ResultSet rs) -> {
                    java.sql.Timestamp lastRun = rs.getTimestamp("last_run");
                    rows.add(new IdlePlan(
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
    public record IdlePlan(String name, Instant lastRun) {
    }
}
