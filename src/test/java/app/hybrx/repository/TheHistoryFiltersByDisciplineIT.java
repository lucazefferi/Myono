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

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.HistoryRow;

/**
 * Le pastiglie dello storico (24/10, Luca: «pillole in alto per filtrare»): il filtro e il conto per disciplina sul
 * database vero. Il filtro sta prima del {@code LIMIT}, o una pagina da tre di una disciplina avrebbe le righe di quella
 * disciplina fra le tre ultime di tutte; e il conto e' delle stesse righe che le pagine elencano - la compagna di una
 * seduta in {@code activities} non conta due volte.
 */
@SpringBootTest
@RequiresDocker
class TheHistoryFiltersByDisciplineIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TrainingHistoryRepository history;

    @Test
    @DisplayName("una pagina di corse ha solo corse, anche le piu' vecchie; i conti per disciplina sono quelli delle pagine")
    void aPageOfOneDiscipline() {
        UUID athlete = ItUsers.insert(jdbc, "storico-pastiglie");
        UUID stranger = ItUsers.insert(jdbc, "storico-pastiglie-altro");
        Instant now = Instant.now();
        // Le corse sono le piu' vecchie: filtrate dopo il LIMIT, la prima pagina da tre non ne avrebbe nessuna.
        for (int i = 0; i < 4; i++) {
            gymSession(athlete, now.minus(Duration.ofHours(i)));
        }
        for (int i = 0; i < 3; i++) {
            activity(athlete, now.minus(Duration.ofDays(10 + i)), "RUNNING");
        }
        activity(athlete, now.minus(Duration.ofDays(20)), "OTHER");
        activity(stranger, now, "RUNNING");

        List<HistoryRow> runs = history.findPage(athlete, "RUNNING", 3, 0);
        assertThat(runs).hasSize(3).allSatisfy(row -> assertThat(row.sport()).isEqualTo("RUNNING"));
        assertThat(history.findPage(athlete, "STRENGTH", 10, 0)).hasSize(4).allSatisfy(row -> assertThat(row.isGym()).isTrue());
        assertThat(history.findPage(athlete, "OTHER", 10, 0)).as("«Altro», l'import che non nomina una disciplina").hasSize(1);
        assertThat(history.findPage(athlete, "SWIMMING", 10, 0)).isEmpty();

        assertThat(history.countBySport(athlete)).as("la compagna di ogni seduta non conta, e l'altro atleta nemmeno")
                .containsOnly(java.util.Map.entry("STRENGTH", 4L), java.util.Map.entry("RUNNING", 3L),
                        java.util.Map.entry("OTHER", 1L));

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, stranger);
    }

    /** Una seduta di palestra finita, con la sua compagna in activities come la scrive la fine di un allenamento. */
    private void gymSession(UUID athlete, Instant startedAt) {
        UUID session = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Gambe', ?, ?)",
                session, athlete, Timestamp.from(startedAt), Timestamp.from(startedAt.plus(Duration.ofHours(1))));
        UUID companion = activity(athlete, startedAt, "STRENGTH");
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time, sport_type,
                                              data_quality)
                VALUES (?, ?, ?, 'IN_APP', ?, ?, 'STRENGTH', 80)""",
                UUID.randomUUID(), athlete, companion, session.toString(), Timestamp.from(startedAt));
    }

    private UUID activity(UUID athlete, Instant start, String sport) {
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id)
                VALUES (?, ?, ?, ?, 'Allenamento', 'MANUAL', ?)""",
                activity, athlete, Timestamp.from(start), sport, "ext-" + activity);
        return activity;
    }
}
