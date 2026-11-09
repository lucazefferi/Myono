package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;

/**
 * Il contesto di una risposta della chat (V136, 04/10) su PostgreSQL: l'atleta è nella lettura, il contesto se
 * ne va con la sua risposta, e la notte toglie solo quello che ha più di quattordici giorni.
 */
@SpringBootTest
@RequiresDocker
class AReplyKeepsWhatItWasGivenIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ChatTurnContextRepository contexts;

    private UUID athlete;
    private UUID other;

    @BeforeEach
    void twoAthletes() {
        jdbc.update("DELETE FROM users");
        athlete = app.hybrx.ItUsers.insert(jdbc, "given");
        other = app.hybrx.ItUsers.insert(jdbc, "other");
    }

    /** Una risposta nella conversazione dell'atleta, che è una sola (V132). */
    private UUID reply(UUID user) {
        UUID message = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO chat_conversations (id, user_id, title) VALUES (?, ?, 'Corsa')
                ON CONFLICT DO NOTHING
                """, UUID.randomUUID(), user);
        UUID conversation = jdbc.queryForObject("SELECT id FROM chat_conversations WHERE user_id = ?", UUID.class, user);
        jdbc.update("INSERT INTO chat_messages (id, conversation_id, user_id, role, content) VALUES (?, ?, ?, 'ASSISTANT', 'ok')",
                message, conversation, user);
        return message;
    }

    private static ChatTurnContextRepository.Row row(String data) {
        return new ChatTurnContextRepository.Row(data, "WEIGHT TREND", "You are myono.", 20, "[]");
    }

    @Test
    @DisplayName("si legge il contesto delle proprie risposte, mai di quelle di un altro atleta")
    void readByItsOwner() {
        UUID mine = reply(athlete);
        UUID theirs = reply(other);
        contexts.save(mine, athlete, row("i miei dati"));
        contexts.save(theirs, other, row("i dati di un altro"));

        assertThat(contexts.forMessages(athlete, List.of(mine, theirs))).containsOnlyKeys(mine);
        assertThat(contexts.forMessages(athlete, List.of(mine)).get(mine).athleteData()).isEqualTo("i miei dati");
        assertThat(contexts.forMessages(athlete, List.of())).isEmpty();
    }

    @Test
    @DisplayName("cancellata la risposta - la compattazione della notte - il contesto se ne va con lei")
    void goneWithItsReply() {
        UUID mine = reply(athlete);
        contexts.save(mine, athlete, row("dati"));

        jdbc.update("DELETE FROM chat_messages WHERE id = ?", mine);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM chat_turn_contexts", Integer.class)).isZero();
    }

    @Test
    @DisplayName("la notte toglie quello che è più vecchio della soglia, e lascia il resto")
    void theNightTakesTheOldOnes() {
        UUID old = reply(athlete);
        UUID fresh = reply(athlete);
        contexts.save(old, athlete, row("vecchio"));
        contexts.save(fresh, athlete, row("nuovo"));
        jdbc.update("UPDATE chat_turn_contexts SET created_at = now() - INTERVAL '15 days' WHERE message_id = ?", old);

        int removed = contexts.deleteOlderThan(Instant.now().minus(java.time.Duration.ofDays(14)), 100);

        assertThat(removed).isEqualTo(1);
        assertThat(contexts.forMessages(athlete, List.of(old, fresh))).containsOnlyKeys(fresh);
    }
}
