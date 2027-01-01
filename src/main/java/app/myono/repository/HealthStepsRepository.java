package app.myono.repository;

import app.myono.dto.HealthStepsUpload;
import app.myono.dto.HealthStepsView;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Every query includes the authenticated athlete. A sync costs one bounded JDBC batch. */
@Repository
public class HealthStepsRepository {
    private final JdbcTemplate jdbc;

    public HealthStepsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /**
     * One row per day and provider; the latest read wins, and only when it changes a figure (10/12: every opening of the app
     * rewrote the last seven days with the same numbers). The day's window is checked by the caller, not stored (S-164).
     */
    public void save(UUID userId, String provider, String zone, Instant observedAt,
            List<HealthStepsUpload.Day> days) {
        // Le calorie del giorno (V168, 20/10) viaggiano con i passi. Una lettura senza (un'app di prima) non cancella quelle di
        // una lettura di prima: COALESCE, come «un campo che non arriva lascia quello che c'era».
        jdbc.batchUpdate("""
                INSERT INTO health_daily_steps
                    (user_id, provider, day, time_zone, steps, active_kcal, basal_kcal, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, provider, day) DO UPDATE SET
                    time_zone = EXCLUDED.time_zone, steps = EXCLUDED.steps,
                    active_kcal = COALESCE(EXCLUDED.active_kcal, health_daily_steps.active_kcal),
                    basal_kcal = COALESCE(EXCLUDED.basal_kcal, health_daily_steps.basal_kcal),
                    observed_at = EXCLUDED.observed_at
                WHERE health_daily_steps.observed_at < EXCLUDED.observed_at
                  AND (health_daily_steps.steps IS DISTINCT FROM EXCLUDED.steps
                    OR health_daily_steps.time_zone IS DISTINCT FROM EXCLUDED.time_zone
                    OR COALESCE(EXCLUDED.active_kcal, health_daily_steps.active_kcal)
                        IS DISTINCT FROM health_daily_steps.active_kcal
                    OR COALESCE(EXCLUDED.basal_kcal, health_daily_steps.basal_kcal)
                        IS DISTINCT FROM health_daily_steps.basal_kcal)
                """, days, 7, (statement, day) -> {
                    statement.setObject(1, userId);
                    statement.setString(2, provider);
                    statement.setObject(3, day.date());
                    statement.setString(4, zone);
                    statement.setInt(5, day.steps());
                    statement.setObject(6, day.activeKcal(), java.sql.Types.INTEGER);
                    statement.setObject(7, day.basalKcal(), java.sql.Types.INTEGER);
                    statement.setTimestamp(8, Timestamp.from(observedAt));
                });
    }

    public List<HealthStepsView> recent(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps
                FROM health_daily_steps WHERE user_id = ?
                ORDER BY day DESC, provider LIMIT 14
                """, HealthStepsRepository::read, userId);
    }

    /**
     * Le stesse letture per il coach: solo se l'atleta ha detto sì al testo che dice che ci vanno.
     *
     * <p>Il blocco del coach arriva al fornitore del modello, e fino al 24/09 la domanda del
     * consenso diceva che i passi non ci entravano (S-130). Il consenso è nella stessa query: un
     * atleta che non ha ancora risposto al testo nuovo ha i suoi passi sulla pagina e niente nel
     * prompt, senza un secondo viaggio al database a ogni domanda.
     */
    public List<HealthStepsView> forTheCoach(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps
                FROM health_daily_steps r WHERE r.user_id = ?
                  AND EXISTS (SELECT 1 FROM health_consents c WHERE c.user_id = r.user_id
                              AND c.scope = ? AND c.text_version >= ?)
                ORDER BY day DESC, provider LIMIT 14
                """, HealthStepsRepository::read, userId, HealthConsentRepository.STEPS,
                HealthConsentRepository.STILL_VALID_FROM);
    }

    private static HealthStepsView read(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new HealthStepsView(row.getString("provider"), row.getObject("day", LocalDate.class),
                row.getString("time_zone"), row.getInt("steps"));
    }

    /**
     * The freshest day this athlete has, for the home.
     *
     * <p>One row, on the index the table was created with: the home is the page opened several
     * times a day, and a figure on it that costs a scan is a figure that costs it for ever. Ordered
     * by day and then by when it was read, so a day observed from two phones shows the reading the
     * athlete asked for last - never a sum, which would count the same walk twice.
     */
    public java.util.Optional<HealthStepsView> latest(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps
                FROM health_daily_steps WHERE user_id = ?
                ORDER BY day DESC, observed_at DESC LIMIT 1
                """, HealthStepsRepository::read, userId).stream().findFirst();
    }

    /**
     * I passi di un giorno, la lettura più recente di quel giorno: mai una somma fra due telefoni, come {@link #latest}.
     */
    public java.util.Optional<HealthStepsView> ofDay(UUID userId, LocalDate day) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps
                FROM health_daily_steps WHERE user_id = ? AND day = ?
                ORDER BY observed_at DESC LIMIT 1
                """, HealthStepsRepository::read, userId, day).stream().findFirst();
    }

    /**
     * Le calorie di un giorno come le ha sommate il telefono (V168): la lettura più recente di quel giorno che le porta, o
     * vuoto. Mai una somma fra due telefoni, come per i passi: sarebbe la stessa giornata contata due volte.
     */
    public java.util.Optional<DayEnergy> energyOf(UUID userId, LocalDate day) {
        return jdbc.query("""
                SELECT active_kcal, basal_kcal FROM health_daily_steps
                WHERE user_id = ? AND day = ? AND active_kcal IS NOT NULL
                ORDER BY observed_at DESC LIMIT 1
                """, (row, index) -> new DayEnergy(row.getInt("active_kcal"),
                        row.getObject("basal_kcal", Integer.class)), userId, day).stream().findFirst();
    }

    /**
     * Il riposo di un giorno senza le attive: la lettura più recente di quel giorno che porta il riposo, o vuoto. Il telefono
     * non manda le attive quando la giornata non ne ha ancora nessuna (un giorno di riposo, 14/12): la somma di Salute senza
     * campioni non è zero, è assente.
     */
    public java.util.Optional<Integer> basalOf(UUID userId, LocalDate day) {
        return jdbc.query("""
                SELECT basal_kcal FROM health_daily_steps
                WHERE user_id = ? AND day = ? AND basal_kcal IS NOT NULL
                ORDER BY observed_at DESC LIMIT 1
                """, (row, index) -> row.getInt("basal_kcal"), userId, day).stream().findFirst();
    }

    /** Se il telefono di questo atleta manda le calorie: un giorno con le calorie dal giorno {@code since} in poi. */
    public boolean sendsEnergySince(UUID userId, LocalDate since) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM health_daily_steps
                               WHERE user_id = ? AND day >= ? AND active_kcal IS NOT NULL)
                """, Boolean.class, userId, since));
    }

    /**
     * I passi medi al giorno fra {@code from} e il giorno prima di {@code until}, per le abitudini della notte: una lettura
     * per giorno, la più recente (mai una somma fra due telefoni), e solo con il consenso che dice che i passi arrivano al
     * coach, come {@link #forTheCoach}.
     */
    public java.util.Optional<StepsAverage> averageForTheCoach(UUID userId, LocalDate from, LocalDate until) {
        return jdbc.query("""
                SELECT COUNT(*)::int AS days, ROUND(AVG(steps))::int AS steps
                FROM (SELECT DISTINCT ON (day) steps
                        FROM health_daily_steps r
                       WHERE r.user_id = ? AND r.day >= ? AND r.day < ?
                         AND EXISTS (SELECT 1 FROM health_consents c WHERE c.user_id = r.user_id
                                     AND c.scope = ? AND c.text_version >= ?)
                       ORDER BY day, observed_at DESC) day
                """, (row, index) -> row.getInt("days") == 0 ? null
                        : new StepsAverage(row.getInt("steps"), row.getInt("days")),
                userId, from, until, HealthConsentRepository.STEPS, HealthConsentRepository.STILL_VALID_FROM)
                .stream().filter(java.util.Objects::nonNull).findFirst();
    }

    /** The steps of each day, the newest reading of a day; only on the athlete's own pages, as it asks no consent for the coach. */
    public java.util.Map<LocalDate, Integer> between(UUID userId, LocalDate from, LocalDate to) {
        java.util.Map<LocalDate, Integer> days = new java.util.HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (day) day, steps FROM health_daily_steps
                 WHERE user_id = ? AND day BETWEEN ? AND ?
                 ORDER BY day, observed_at DESC
                """, row -> {
                    days.put(row.getObject("day", LocalDate.class), row.getInt("steps"));
                }, userId, from, to);
        return days;
    }

    /** I passi medi al giorno, e su quanti giorni: una media di tre giorni e una di trenta non dicono la stessa cosa. */
    public record StepsAverage(int steps, int days) {
    }

    /** Le calorie attive e a riposo di un giorno, dal telefono; quelle a riposo possono mancare. */
    public record DayEnergy(int activeKcal, Integer basalKcal) {
    }

    public void deleteForUser(UUID userId) {
        jdbc.update("DELETE FROM health_daily_steps WHERE user_id = ?", userId);
    }

    /**
     * Removes at most {@code limit} days older than {@code oldestKept}, whoever they belong to. A
     * slice: the caller loops ({@code SlicedPurge}). S-188: steps are kept twelve months.
     */
    public int deleteBefore(LocalDate oldestKept, int limit) {
        return jdbc.update("""
                DELETE FROM health_daily_steps WHERE ctid IN (
                    SELECT ctid FROM health_daily_steps WHERE day < ? LIMIT ?)
                """, oldestKept, limit);
    }
}
