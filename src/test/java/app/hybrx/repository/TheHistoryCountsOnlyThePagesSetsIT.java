package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.HistoryRow;

/**
 * Lo storico conta le serie delle sedute della pagina, non di tutte (scan, giro 3, S-166).
 *
 * <p>Le due sottoquery sulle serie stavano dentro il ramo della palestra, prima di
 * {@code ORDER BY ... LIMIT}: PostgreSQL le calcolava per ogni seduta dell'atleta a ogni pagina - con
 * tre anni di palestra 68 ms e 43.500 buffer per mostrarne dieci, mentre il javadoc diceva «un
 * piccolo indice per riga su una pagina di venti». Qui il piano vero: le serie si leggono tante
 * volte quante sono le righe della pagina, non le sedute. E le righe restano le stesse.
 */
@SpringBootTest
@RequiresDocker
class TheHistoryCountsOnlyThePagesSetsIT extends DatabaseIntegrationTestBase {

    private static final int SESSIONS = 30;
    private static final int PAGE = 5;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TrainingHistoryRepository history;

    @Test
    @DisplayName("trenta sedute, una pagina da cinque: le serie si leggono per cinque, e i numeri sono giusti")
    void onlyThePageIsCounted() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "storico-serie");
        Instant now = Instant.now();
        for (int i = 0; i < SESSIONS; i++) {
            gymSession(athlete, now.minus(Duration.ofDays(i)), 4, 3);
        }

        List<HistoryRow> page = history.findPage(athlete, PAGE, 0);
        assertThat(page).hasSize(PAGE).allSatisfy(row -> {
            assertThat(row.setsDone()).isEqualTo(3);
            assertThat(row.setsTotal()).isEqualTo(4);
        });

        String plan = jdbc.queryForObject("EXPLAIN (ANALYZE, FORMAT JSON) "
                + TrainingHistoryRepository.PAGE_SQL.replaceFirst("\\?", "'" + athlete + "'")
                        .replaceFirst("\\?", "'" + athlete + "'")
                        .replaceFirst("\\?", Integer.toString(PAGE))
                        .replaceFirst("\\?", "0"), String.class);
        long loops = loopsOver(new ObjectMapper().readTree(plan).get(0).get("Plan"), "workout_set_logs");
        assertThat(loops).as("volte che il piano legge le serie").isLessThanOrEqualTo(2L * PAGE);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /** Somma i giri dei nodi che leggono la tabella, in tutto l'albero del piano. */
    private static long loopsOver(JsonNode node, String table) {
        long loops = table.equals(node.path("Relation Name").asText()) ? node.path("Actual Loops").asLong() : 0;
        for (JsonNode child : node.path("Plans")) {
            loops += loopsOver(child, table);
        }
        return loops;
    }

    private void gymSession(UUID athlete, Instant startedAt, int sets, int done) {
        UUID session = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Gambe', ?, ?)",
                session, athlete, Timestamp.from(startedAt), Timestamp.from(startedAt.plus(Duration.ofHours(1))));
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 1, 'Squat')",
                exercise, session);
        for (int i = 0; i < sets; i++) {
            jdbc.update("INSERT INTO workout_set_logs (id, exercise_note_id, position, completed) VALUES (?, ?, ?, ?)",
                    UUID.randomUUID(), exercise, i + 1, i < done);
        }
    }
}
