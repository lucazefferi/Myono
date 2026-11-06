package app.hybrx.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Fin dove l'atleta ha visto la chat ({@code chat_conversations.coach_seen_at}, V207): se il coach ha scritto dopo, e
 * l'apertura che lo segna. L'atleta è in ogni query.
 */
@Repository
public class ChatSeenRepository {

    private final JdbcTemplate jdbc;

    public ChatSeenRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Se nella sua conversazione c'è un messaggio del coach dopo l'ultima apertura (o una conversazione mai aperta con un
     * messaggio del coach). Una lettura per pagina, sull'indice dei messaggi per atleta e ora.
     */
    public boolean unread(UUID userId) {
        Boolean any = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM chat_messages m JOIN chat_conversations c ON c.id = m.conversation_id
                    WHERE m.user_id = ? AND c.user_id = ? AND m.role = 'ASSISTANT'
                      AND (c.coach_seen_at IS NULL OR m.created_at > c.coach_seen_at))
                """, Boolean.class, userId, userId);
        return Boolean.TRUE.equals(any);
    }

    /**
     * Fin dove la conversazione è vista, senza segnarla: per la chat preparata in sottofondo (06/11), che conta i «Nuovo»
     * ma non è ancora stata guardata. Vuoto senza una conversazione; {@link Instant#EPOCH} per una mai aperta.
     */
    public Optional<Instant> seenUntil(UUID userId) {
        java.util.List<Instant> seen = jdbc.query("SELECT coach_seen_at FROM chat_conversations WHERE user_id = ?",
                (rs, n) -> {
                    Timestamp at = rs.getTimestamp(1);
                    return at == null ? Instant.EPOCH : at.toInstant();
                }, userId);
        return seen.stream().min(Instant::compareTo);
    }

    /**
     * Segna la conversazione vista adesso, e dice fin dove era vista prima: i messaggi del coach dopo quell'ora sono i
     * «Nuovo» di questa apertura. Vuoto senza una conversazione; {@link Instant#EPOCH} per una mai aperta.
     */
    public Optional<Instant> seeNow(UUID userId, Instant now) {
        return jdbc.query("""
                UPDATE chat_conversations c SET coach_seen_at = ?
                FROM chat_conversations before
                WHERE before.id = c.id AND c.user_id = ?
                RETURNING before.coach_seen_at
                """, (rs, n) -> {
            Timestamp was = rs.getTimestamp(1);
            return was == null ? Instant.EPOCH : was.toInstant();
        }, Timestamp.from(now), userId).stream().findFirst();
    }
}
