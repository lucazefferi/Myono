package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * Fin dove l'atleta ha visto la chat (V207) su PostgreSQL: il pallino c'è finché un messaggio del coach è dopo l'ultima
 * apertura, aprirla lo spegne e dice fin dove era vista prima, e un messaggio dell'atleta non lo accende. Ogni atleta il suo.
 */
@SpringBootTest
@RequiresDocker
class ChatSeenRepositoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ChatSeenRepository seen;

    private UUID conversation(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title) VALUES (?, ?, 'chat')", id, athlete);
        return id;
    }

    private void message(UUID conversation, UUID athlete, String role, Instant at) {
        jdbc.update("INSERT INTO chat_messages (id, conversation_id, user_id, role, content, created_at) VALUES (?, ?, ?, ?, 'x', ?)",
                UUID.randomUUID(), conversation, athlete, role, Timestamp.from(at));
    }

    @Test
    @DisplayName("mai aperta con un messaggio del coach: nuovo; aperta: visto; poi il coach riscrive: di nuovo nuovo")
    void theDotComesAndGoes() {
        UUID athlete = ItUsers.insert(jdbc, "chat-vista");
        UUID other = ItUsers.insert(jdbc, "chat-vista-altro");
        UUID chat = conversation(athlete);
        Instant ten = Instant.parse("2026-11-05T10:00:00Z");
        message(chat, athlete, "ASSISTANT", ten);

        assertThat(seen.unread(athlete)).isTrue();
        assertThat(seen.unread(other)).as("un altro atleta non vede il mio").isFalse();

        assertThat(seen.seeNow(athlete, ten.plusSeconds(60))).as("mai aperta: tutto era nuovo").contains(Instant.EPOCH);
        assertThat(seen.unread(athlete)).isFalse();

        message(chat, athlete, "USER", ten.plusSeconds(120));
        assertThat(seen.unread(athlete)).as("un messaggio dell'atleta non accende il pallino").isFalse();

        message(chat, athlete, "ASSISTANT", ten.plusSeconds(180));
        assertThat(seen.unread(athlete)).isTrue();
        assertThat(seen.seeNow(athlete, ten.plusSeconds(240))).as("fin dove era vista").contains(ten.plusSeconds(60));
        assertThat(seen.unread(athlete)).isFalse();
        assertThat(seen.seeNow(other, ten)).as("senza conversazione, niente").isEmpty();
    }

    @Test
    @DisplayName("leggere fin dove è vista non la segna: la chat preparata in sottofondo lascia il pallino com'è")
    void readingDoesNotSee() {
        UUID athlete = ItUsers.insert(jdbc, "chat-letta");
        UUID chat = conversation(athlete);
        Instant ten = Instant.parse("2026-11-06T10:00:00Z");
        message(chat, athlete, "ASSISTANT", ten);

        assertThat(seen.seenUntil(athlete)).as("mai aperta").contains(Instant.EPOCH);
        assertThat(seen.unread(athlete)).as("letta, non vista").isTrue();
        seen.seeNow(athlete, ten.plusSeconds(60));
        assertThat(seen.seenUntil(athlete)).contains(ten.plusSeconds(60));
        assertThat(seen.seenUntil(ItUsers.insert(jdbc, "chat-letta-altro"))).as("senza conversazione").isEmpty();
    }
}
