package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.ChatMessage;

/**
 * Il buongiorno di oggi, che il messaggio sul sonno di stanotte conferma o cambia (23/11, {@code DayBookends}): il messaggio
 * del coach con il segno dell'apertura, da oggi in poi, il più recente. Non quello di ieri, non un messaggio dell'atleta che
 * per caso contiene le stesse parole, non la buonanotte.
 */
@SpringBootTest
@RequiresDocker
class TheGoodMorningIsFoundIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ChatMessageRepository messages;

    @Test
    @DisplayName("il buongiorno di oggi del coach, e nient'altro")
    void todaysOpeningOnly() {
        UUID athlete = ItUsers.insert(jdbc, "buongiorno");
        UUID conversation = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title) VALUES (?, ?, 'x')", conversation, athlete);
        Instant startOfToday = Instant.now().minus(Duration.ofHours(3));
        message(conversation, athlete, "ASSISTANT", "ieri", "DAY:OPENING", startOfToday.minus(Duration.ofHours(20)));
        message(conversation, athlete, "USER", "parole mie", "DAY:OPENING", startOfToday.plusSeconds(60));
        message(conversation, athlete, "ASSISTANT", "buonanotte", "DAY:CLOSING", startOfToday.plusSeconds(120));
        message(conversation, athlete, "ASSISTANT", "oggi", "TODAY,DAY:OPENING", startOfToday.plusSeconds(30));

        assertThat(messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                        athlete, ChatMessage.Role.ASSISTANT, ChatMessage.markOf(ChatMessage.OfTheDay.OPENING), startOfToday))
                .map(ChatMessage::getContent).contains("oggi");
        assertThat(messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                        UUID.randomUUID(), ChatMessage.Role.ASSISTANT, "DAY:OPENING", startOfToday))
                .as("un altro atleta non lo trova").isEmpty();

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private void message(UUID conversation, UUID athlete, String role, String content, String links, Instant at) {
        jdbc.update("""
                INSERT INTO chat_messages (id, conversation_id, user_id, role, content, links, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", UUID.randomUUID(), conversation, athlete, role, content, links,
                java.sql.Timestamp.from(at));
    }
}
