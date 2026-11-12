package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * I lavori notturni del modello girano solo sugli account attivi.
 *
 * <p>{@code OPERAZIONI.md}: «SUSPENDED is the deliberate lock-out». Eppure le intuizioni notturne e
 * la compattazione della chat trovavano i loro atleti senza guardare lo stato: ogni notte i dati di
 * un account chiuso fuori andavano al fornitore, e la chiamata si pagava (scan, giro 3, S-171). Un
 * account PENDING nemmeno: non è mai entrato.
 */
@SpringBootTest
@RequiresDocker
class ASuspendedAccountIsNotWorkedAtNightIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private UserActivitySummaryRepository engaged;
    @Autowired
    private ChatMessageRepository messages;

    @Test
    @DisplayName("un atleta sospeso o mai attivato non entra nel lavoro della notte, uno attivo sì")
    void onlyActiveAccounts() {
        UUID active = athlete("ACTIVE");
        UUID suspended = athlete("SUSPENDED");
        UUID pending = athlete("PENDING");

        Instant since = Instant.now().minus(Duration.ofDays(2));
        assertThat(engaged.findEngagedSince(since, LocalDate.now().minusDays(2)))
                .contains(active).doesNotContain(suspended, pending);
        assertThat(messages.findUsersWithMoreMessagesThan(2))
                .contains(active).doesNotContain(suspended, pending);

        for (UUID id : new UUID[] {active, suspended, pending}) {
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    /** Un atleta con un allenamento di ieri e tre messaggi in chat. */
    private UUID athlete(String status) {
        UUID id = ItUsers.insert(jdbc, "notte-" + status.toLowerCase());
        jdbc.update("UPDATE users SET account_status = ? WHERE id = ?", status, id);
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id)
                VALUES (?, ?, now() - interval '1 day', 'RUN', 'Corsa', 'MANUAL', ?)""",
                UUID.randomUUID(), id, UUID.randomUUID().toString());
        UUID conversation = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title) VALUES (?, ?, 'x')", conversation, id);
        for (int i = 0; i < 3; i++) {
            jdbc.update("""
                    INSERT INTO chat_messages (id, conversation_id, user_id, role, content)
                    VALUES (?, ?, ?, 'USER', 'ciao')""", UUID.randomUUID(), conversation, id);
        }
        return id;
    }
}
