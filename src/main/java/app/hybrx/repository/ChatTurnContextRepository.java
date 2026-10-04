package app.hybrx.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The context the model was given for a chat reply (V136, 04/10), one row per reply, kept fourteen days.
 *
 * <p>The athlete is in every read, as everywhere in this package: the page asks for the contexts of the
 * replies it is drawing, and gets only those of the athlete it is drawing them for.
 */
@Repository
public class ChatTurnContextRepository {

    /** A row as stored: the tools are JSON, read by {@code ChatTurnContexts}. */
    public record Row(String athleteData, String serverFacts, String rules, int historyMessages, String tools) {
    }

    private final JdbcTemplate jdbc;

    public ChatTurnContextRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Keeps the context of one reply. Once: a reply is written once, and so is what it was given. */
    public void save(UUID messageId, UUID userId, Row row) {
        jdbc.update("""
                INSERT INTO chat_turn_contexts (message_id, user_id, athlete_data, server_facts, rules,
                                                history_messages, tools)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (message_id) DO NOTHING
                """, messageId, userId, row.athleteData(), row.serverFacts(), row.rules(),
                row.historyMessages(), row.tools());
    }

    /**
     * The contexts of these replies, of this athlete only, in one query for the whole page: a read per
     * reply would be sixty queries for a conversation of sixty messages.
     */
    public Map<UUID, Row> forMessages(UUID userId, Collection<UUID> messageIds) {
        Map<UUID, Row> byMessage = new HashMap<>();
        if (messageIds.isEmpty()) {
            return byMessage;
        }
        new NamedParameterJdbcTemplate(jdbc).query("""
                SELECT message_id, athlete_data, server_facts, rules, history_messages, tools
                  FROM chat_turn_contexts
                 WHERE user_id = :user AND message_id IN (:ids)
                """, new MapSqlParameterSource().addValue("user", userId).addValue("ids", messageIds),
                (java.sql.ResultSet rs) -> {
                    byMessage.put(rs.getObject("message_id", UUID.class), new Row(
                            rs.getString("athlete_data"), rs.getString("server_facts"), rs.getString("rules"),
                            rs.getInt("history_messages"), rs.getString("tools")));
                });
        return byMessage;
    }

    /**
     * Removes up to {@code limit} contexts written before {@code before}; the night calls it in slices
     * ({@code SlicedPurge}).
     *
     * @return how many it removed
     */
    public int deleteOlderThan(Instant before, int limit) {
        return jdbc.update("""
                DELETE FROM chat_turn_contexts
                 WHERE message_id IN (SELECT message_id FROM chat_turn_contexts WHERE created_at < ? LIMIT ?)
                """, Timestamp.from(before), limit);
    }
}
