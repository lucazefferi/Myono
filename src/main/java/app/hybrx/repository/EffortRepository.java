package app.hybrx.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * «Quanto hai spinto?» (07/11, V213): lo sforzo da 1 a 10 che l'atleta dice di un allenamento, sulla sua riga di
 * {@code activities}. L'atleta è in ogni query.
 *
 * <p>Un {@code UPDATE} suo, e non un campo dell'entità: {@code Activity} non ha {@code @DynamicUpdate}, e un salvataggio
 * dell'allenamento che riscrive la riga intera rimetterebbe lo sforzo com'era quando l'aveva letta (la spunta persa del
 * 26/09, {@code src/main/java/CLAUDE.md}). Questa colonna la scrive un gesto solo.
 */
@Repository
public class EffortRepository {

    /** Un allenamento che aspetta lo sforzo: la riga, il suo titolo o lo sport, e quando è cominciato. */
    public record Waiting(UUID activityId, String title, String sportType, Instant startTime) {
    }

    private final JdbcTemplate jdbc;

    public EffortRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Segna lo sforzo di un allenamento dell'atleta.
     *
     * @return se la riga c'era, ed era sua
     */
    public boolean rate(UUID userId, UUID activityId, int effort) {
        return jdbc.update("""
                UPDATE activities SET effort = ?, effort_at = now() WHERE id = ? AND user_id = ?
                """, (short) effort, activityId, userId) == 1;
    }

    /** Un allenamento dell'atleta cominciato da {@code since} e ancora senza sforzo, o vuoto. */
    public Optional<Waiting> unrated(UUID userId, UUID activityId, Instant since) {
        return jdbc.query("""
                SELECT id, title, sport_type, start_time FROM activities
                 WHERE id = ? AND user_id = ? AND start_time >= ? AND effort IS NULL
                """, EffortRepository::waitingOf, activityId, userId, Timestamp.from(since)).stream().findFirst();
    }

    /**
     * L'allenamento più recente cominciato da {@code since} che non ha ancora lo sforzo, fra quelli che non sono in
     * {@code later} (i «Dopo» di questa visita). Uno solo: la carta chiede di uno alla volta, l'ultimo.
     */
    public Optional<Waiting> waiting(UUID userId, Instant since, java.util.Collection<UUID> later) {
        // Qualche riga e il filtro in Java: i «Dopo» di una visita sono uno o due, e un array di UUID come parametro il
        // driver non lo sa inferire.
        return jdbc.query("""
                SELECT id, title, sport_type, start_time FROM activities
                 WHERE user_id = ? AND start_time >= ? AND start_time <= now() AND effort IS NULL
                 ORDER BY start_time DESC, id DESC LIMIT ?
                """, EffortRepository::waitingOf, userId, Timestamp.from(since), (later == null ? 0 : later.size()) + 1)
                .stream().filter(one -> later == null || !later.contains(one.activityId())).findFirst();
    }

    private static Waiting waitingOf(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Waiting(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("sport_type"),
                rs.getTimestamp("start_time").toInstant());
    }
}
