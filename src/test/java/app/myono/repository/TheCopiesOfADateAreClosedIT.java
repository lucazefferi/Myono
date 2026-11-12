package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * V216: le copie di una data scritte fra le note prima del 03/10 si chiudono (07/11, Luca, con la pagina della memoria:
 * <i>«tiene a memoria delle note vecchissime e superate»</i>). Si rifà il suo SQL sulle righe della prova, com'è in
 * produzione: la data segnata e la seduta saltata con le parole si chiudono; una nota che parla di un test senza la
 * forma della copia, una nota chiesta dall'atleta e una già chiusa restano come sono.
 */
@SpringBootTest
@RequiresDocker
class TheCopiesOfADateAreClosedIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("le due forme delle copie si chiudono in «Non più vere»; il resto non si tocca")
    void theCopiesAreClosed() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "v216");
        UUID test = note(athlete, "Ha in programma un test il 25/12/2026: Test palestra", "SELF_REPORT");
        UUID back = note(athlete, "Ha in programma il rientro all'attività il 19/11/2026: Test (Avevi sospeso trekking)",
                "SELF_REPORT");
        UUID skipped = note(athlete,
                "Ha scelto di non allenarsi: Domani ho sessione di corsa e volevo preservare le gambe (walking previsto il 2026-09-22)",
                "SELF_REPORT");
        UUID hurt = note(athlete, "Infortunio: male al polpaccio (corsa prevista il 2026-09-18)", "SELF_REPORT");
        UUID said = note(athlete, "Preferisce fare i test il sabato mattina.", "SELF_REPORT");
        UUID asked = note(athlete, "Ha in programma una gara il 03/05/2026: Milano", "CHAT_NOTE");
        UUID knee = note(athlete, "Dolore al ginocchio destro durante la corsa.", "CHAT_SUMMARY");

        jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V216__the_copies_of_a_date_are_closed.sql"),
                StandardCharsets.UTF_8).replaceFirst("SET LOCAL lock_timeout = '5s';", ""));

        assertThat(because(test)).isEqualTo("copy");
        assertThat(because(back)).isEqualTo("copy");
        assertThat(because(skipped)).isEqualTo("copy");
        assertThat(because(hurt)).isEqualTo("copy");
        assertThat(open(said)).as("una nota vera sui test, senza la forma della copia").isTrue();
        assertThat(open(asked)).as("una nota chiesta dall'atleta").isTrue();
        assertThat(open(knee)).as("il riassunto della chat").isTrue();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private UUID note(UUID athlete, String content, String source) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO ai_memory (id, user_id, content, embedding, source, created_at)
                VALUES (?, ?, ?, array_fill(0.1::real, ARRAY[1536])::vector, ?, now() - interval '40 days')""",
                id, athlete, content, source);
        return id;
    }

    private String because(UUID note) {
        return jdbc.queryForObject("SELECT resolved_because FROM ai_memory WHERE id = ? AND resolved_at IS NOT NULL",
                String.class, note);
    }

    private boolean open(UUID note) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT resolved_at IS NULL FROM ai_memory WHERE id = ?",
                Boolean.class, note));
    }
}
