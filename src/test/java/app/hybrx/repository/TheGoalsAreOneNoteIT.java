package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.MemorySource;

/**
 * La frase sugli obiettivi è una nota sola, l'ultima (scan, giri 5 e 6).
 *
 * <p>{@code replaceTheOne} toglie la nota {@code PROFILE} di prima e scrive quella nuova in una
 * transazione sola, dopo la chiamata che l'ha trasformata in vettore: le note dell'atleta restano, e
 * quelle di un altro atleta non si toccano.
 */
@SpringBootTest
@RequiresDocker
class TheGoalsAreOneNoteIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AiMemoryRepository memories;

    @Test
    @DisplayName("la frase nuova sostituisce la vecchia, e nient'altro cambia")
    void theNewSentenceReplacesTheOld() {
        UUID athlete = ItUsers.insert(jdbc, "obiettivi-una");
        UUID other = ItUsers.insert(jdbc, "obiettivi-altro");
        float[] vector = new float[1536];
        Arrays.fill(vector, 0.1f);
        memories.save(UUID.randomUUID(), athlete, "Maratona a marzo", vector, MemorySource.PROFILE);
        memories.save(UUID.randomUUID(), athlete, "Ginocchio destro", vector, MemorySource.CHAT_NOTE);
        memories.save(UUID.randomUUID(), other, "Hyrox a maggio", vector, MemorySource.PROFILE);

        memories.replaceTheOne(UUID.randomUUID(), athlete, "Mezza a febbraio", vector, MemorySource.PROFILE);

        assertThat(jdbc.queryForList(
                "SELECT source || ':' || content FROM ai_memory WHERE user_id = ? ORDER BY source",
                String.class, athlete))
                .containsExactly("CHAT_NOTE:Ginocchio destro", "PROFILE:Mezza a febbraio");
        assertThat(jdbc.queryForList("SELECT content FROM ai_memory WHERE user_id = ?", String.class, other))
                .as("gli obiettivi di un altro atleta non si toccano")
                .containsExactly("Hyrox a maggio");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }
}
