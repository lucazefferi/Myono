package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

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
 * La potatura delle note scritte dall'applicazione conta anche quelle raccolte da ciò che l'atleta
 * ha detto altrove (scan, giro 3, S-186).
 *
 * <p>{@code MemorySource.isGenerated()} includeva {@code SELF_REPORT}, e DECISIONI diceva che la
 * potatura le può togliere; le due query ne contavano due su tre. Le note dei check-up, delle date
 * segnate e delle sedute saltate crescevano senza tetto: oltre le 500 più recenti la pagina non le
 * mostrava più, e la ricerca del coach le trovava ancora. Le note a mano restano fuori: quelle se ne
 * vanno solo quando l'atleta le toglie.
 */
@SpringBootTest
@RequiresDocker
class TheNotesTheAthleteToldArePrunedIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AiMemoryRepository memories;

    @Test
    @DisplayName("tre note dette, due intuizioni, una a mano: se ne tengono due generate, la più vecchia prima")
    void selfReportsCountAndGo() {
        UUID athlete = ItUsers.insert(jdbc, "note-dette");
        note(athlete, "SELF_REPORT", 10);
        note(athlete, "SELF_REPORT", 9);
        note(athlete, "SELF_REPORT", 8);
        note(athlete, "INSIGHT", 2);
        note(athlete, "INSIGHT", 1);
        note(athlete, "CHAT_NOTE", 20);

        assertThat(memories.countGeneratedFor(athlete)).isEqualTo(5);
        assertThat(memories.pruneOldestGenerated(athlete, 2)).isEqualTo(3);
        assertThat(jdbc.queryForList("SELECT source FROM ai_memory WHERE user_id = ? ORDER BY source",
                String.class, athlete)).containsExactly("CHAT_NOTE", "INSIGHT", "INSIGHT");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private void note(UUID athlete, String source, int daysAgo) {
        jdbc.update("""
                INSERT INTO ai_memory (id, user_id, content, embedding, source, created_at)
                VALUES (?, ?, 'nota', array_fill(0.1::real, ARRAY[1536])::vector, ?,
                        now() - make_interval(days => ?))""",
                UUID.randomUUID(), athlete, source, daysAgo);
    }
}
