package app.myono.repository;

import app.myono.dto.HealthSleepUpload;
import app.myono.dto.HealthSleepView;
import app.myono.dto.SleepAverage;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Ogni query nomina l'atleta, e una lettura costa un batch JDBC limitato. Come per i passi. */
@Repository
public class HealthSleepRepository {
    /**
     * Which reading of a day counts, in an ORDER BY after the day: the one the athlete wrote, then the latest (02/01, Davide:
     * «Garmin sul sonno è una merda»). One rule for every query that wants one night a day.
     */
    static final String BEST_FIRST = "(provider = 'MANUAL') DESC, observed_at DESC";

    private final JdbcTemplate jdbc;

    public HealthSleepRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /**
     * One row per night and provider; the latest read wins, and only when it changes the night (10/12, as for the steps).
     * The night's window is checked by the caller, not stored (S-164).
     */
    public void save(UUID userId, String provider, String zone, Instant observedAt,
            List<HealthSleepUpload.Night> nights) {
        jdbc.batchUpdate("""
                INSERT INTO health_sleep_nights
                    (user_id, provider, day, time_zone, minutes_asleep, stages, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, provider, day) DO UPDATE SET
                    time_zone = EXCLUDED.time_zone, minutes_asleep = EXCLUDED.minutes_asleep,
                    stages = COALESCE(EXCLUDED.stages, health_sleep_nights.stages),
                    observed_at = EXCLUDED.observed_at
                WHERE health_sleep_nights.observed_at < EXCLUDED.observed_at
                  AND (health_sleep_nights.minutes_asleep IS DISTINCT FROM EXCLUDED.minutes_asleep
                    OR health_sleep_nights.time_zone IS DISTINCT FROM EXCLUDED.time_zone
                    OR COALESCE(EXCLUDED.stages, health_sleep_nights.stages)
                        IS DISTINCT FROM health_sleep_nights.stages)
                """, nights, 7, (statement, night) -> {
                    statement.setObject(1, userId);
                    statement.setString(2, provider);
                    statement.setObject(3, night.date());
                    statement.setString(4, zone);
                    statement.setInt(5, night.minutes());
                    statement.setString(6, app.myono.dto.PhoneShapesText.stages(night.stages()));
                    statement.setTimestamp(7, Timestamp.from(observedAt));
                });
    }

    public List<HealthSleepView> recent(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, minutes_asleep
                FROM health_sleep_nights WHERE user_id = ?
                ORDER BY day DESC, provider LIMIT 14
                """, HealthSleepRepository::read, userId);
    }

    /**
     * Le stesse letture per il coach: solo se l'atleta ha detto sì al testo che dice che ci vanno.
     *
     * <p>Il blocco del coach arriva al fornitore del modello, e fino al 24/09 la domanda del
     * consenso diceva che il sonno non ci entrava (S-130). Il consenso è nella stessa query: un
     * atleta che non ha ancora risposto al testo nuovo ha le sue letture sulla pagina e niente nel
     * prompt, senza un secondo viaggio al database a ogni domanda.
     */
    public List<HealthSleepView> forTheCoach(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, minutes_asleep
                FROM health_sleep_nights r WHERE r.user_id = ?
                  AND EXISTS (SELECT 1 FROM health_consents c WHERE c.user_id = r.user_id
                              AND c.scope = ? AND c.text_version >= ?)
                  AND (r.provider = 'MANUAL' OR NOT EXISTS (SELECT 1 FROM health_sleep_nights m
                              WHERE m.user_id = r.user_id AND m.day = r.day AND m.provider = 'MANUAL'))
                ORDER BY day DESC, provider LIMIT 14
                """, HealthSleepRepository::read, userId, HealthConsentRepository.SLEEP,
                HealthConsentRepository.STILL_VALID_FROM);
    }

    /**
     * Le notti dal {@code from} al {@code to}, una per giorno - la piu' recente se due telefoni hanno letto la stessa - per
     * il grafico della qualita' del sonno nel check-up (22/11): al piu' 96 righe, su un intervallo di giorni.
     */
    public List<HealthSleepView> nightsBetween(UUID userId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT DISTINCT ON (day) provider, day, time_zone, minutes_asleep
                FROM health_sleep_nights WHERE user_id = ? AND day BETWEEN ? AND ?
                ORDER BY day, %s
                """.formatted(BEST_FIRST), HealthSleepRepository::read, userId, from, to);
    }

    /**
     * The stages of the athlete's latest night that has them, for the home's sleep tile and the sleep page (15/12): the
     * night and its zone with the stretches, one row on the index the table was born with. Not those of a night corrected by
     * hand: the steps of nine minutes under a four hours' number.
     */
    public java.util.Optional<NightStages> latestStages(UUID userId) {
        return jdbc.query("""
                SELECT day, time_zone, stages
                FROM health_sleep_nights n WHERE user_id = ? AND stages IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM health_sleep_nights m
                                  WHERE m.user_id = n.user_id AND m.day = n.day AND m.provider = 'MANUAL')
                ORDER BY day DESC, observed_at DESC LIMIT 1
                """, (row, index) -> new NightStages(row.getObject("day", LocalDate.class),
                        row.getString("time_zone"), app.myono.dto.PhoneShapesText.stages(row.getString("stages"))),
                userId).stream().findFirst();
    }

    /** A night's stretches as stored: the day of waking, the zone its window was read in, the stretches in order. */
    public record NightStages(LocalDate day, String zone, List<app.myono.dto.PhoneShapesText.Stage> stages) {
        public NightStages {
            stages = stages == null ? List.of() : List.copyOf(stages);
        }
    }

    /** L'ultima notte, per la home: una riga sull'indice con cui la tabella e' nata. */
    public java.util.Optional<HealthSleepView> latest(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, minutes_asleep
                FROM health_sleep_nights WHERE user_id = ?
                ORDER BY day DESC, %s LIMIT 1
                """.formatted(BEST_FIRST), HealthSleepRepository::read, userId).stream().findFirst();
    }

    /** The reading that counts for one night, only with the consent that says sleep reaches the coach. */
    public java.util.Optional<HealthSleepView> nightForTheCoach(UUID userId, LocalDate day) {
        return jdbc.query("""
                SELECT provider, day, time_zone, minutes_asleep
                FROM health_sleep_nights r WHERE r.user_id = ? AND r.day = ?
                  AND EXISTS (SELECT 1 FROM health_consents c WHERE c.user_id = r.user_id
                              AND c.scope = ? AND c.text_version >= ?)
                ORDER BY %s LIMIT 1
                """.formatted(BEST_FIRST), HealthSleepRepository::read, userId, day, HealthConsentRepository.SLEEP,
                HealthConsentRepository.STILL_VALID_FROM).stream().findFirst();
    }

    /** Takes back the night written by hand: the phone's reading, if there is one, counts again. */
    public void deleteByHand(UUID userId, LocalDate day) {
        jdbc.update("DELETE FROM health_sleep_nights WHERE user_id = ? AND day = ? AND provider = 'MANUAL'", userId, day);
    }

    public void deleteForUser(UUID userId) {
        jdbc.update("DELETE FROM health_sleep_nights WHERE user_id = ?", userId);
    }

    /**
     * Removes at most {@code limit} nights older than {@code oldestKept}, whoever they belong to. A
     * slice: the caller loops ({@code SlicedPurge}). S-188: sleep is kept twelve months.
     */
    public int deleteBefore(LocalDate oldestKept, int limit) {
        return jdbc.update("""
                DELETE FROM health_sleep_nights WHERE ctid IN (
                    SELECT ctid FROM health_sleep_nights WHERE day < ? LIMIT ?)
                """, oldestKept, limit);
    }

    /**
     * The average night since {@code since}, empty when there is none.
     *
     * <p>One reading per night, the latest: an athlete whose two phones both read Tuesday night
     * would otherwise have that night counted twice. On the index the table was born with.
     */
    public java.util.Optional<SleepAverage> averageSince(UUID userId, LocalDate since) {
        return jdbc.query("""
                SELECT COUNT(*)::int AS nights, ROUND(AVG(minutes_asleep))::int AS minutes
                FROM (SELECT DISTINCT ON (day) minutes_asleep
                        FROM health_sleep_nights
                       WHERE user_id = ? AND day >= ?
                       ORDER BY day, %s) night
                """.formatted(BEST_FIRST), (row, index) -> row.getInt("nights") == 0 ? null
                        : new SleepAverage(row.getInt("minutes"), row.getInt("nights")),
                userId, since).stream().filter(java.util.Objects::nonNull).findFirst();
    }

    /**
     * La notte media fra {@code from} e il giorno prima di {@code until}, per le abitudini della notte: solo con il consenso
     * che dice che il sonno arriva al coach, nella stessa query, come {@link #forTheCoach}. L'abitudine sta nelle note che
     * il coach legge, e senza consenso non ci deve arrivare nemmeno come media (22/10).
     */
    public java.util.Optional<SleepAverage> averageForTheCoach(UUID userId, LocalDate from, LocalDate until) {
        return jdbc.query("""
                SELECT COUNT(*)::int AS nights, ROUND(AVG(minutes_asleep))::int AS minutes
                FROM (SELECT DISTINCT ON (day) minutes_asleep
                        FROM health_sleep_nights r
                       WHERE r.user_id = ? AND r.day >= ? AND r.day < ?
                         AND EXISTS (SELECT 1 FROM health_consents c WHERE c.user_id = r.user_id
                                     AND c.scope = ? AND c.text_version >= ?)
                       ORDER BY day, %s) night
                """.formatted(BEST_FIRST), (row, index) -> row.getInt("nights") == 0 ? null
                        : new SleepAverage(row.getInt("minutes"), row.getInt("nights")),
                userId, from, until, HealthConsentRepository.SLEEP, HealthConsentRepository.STILL_VALID_FROM)
                .stream().filter(java.util.Objects::nonNull).findFirst();
    }

    private static HealthSleepView read(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new HealthSleepView(row.getString("provider"), row.getObject("day", LocalDate.class),
                row.getString("time_zone"), row.getInt("minutes_asleep"));
    }
}
