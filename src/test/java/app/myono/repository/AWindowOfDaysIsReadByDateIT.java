package app.myono.repository;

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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HistoryRow;

/**
 * Una finestra di giorni si legge per data, su un PostgreSQL vero (03/10).
 *
 * <p>Quattro blocchi del prompt - «gli ultimi 7 giorni», «gli ultimi 14», «le ultime 4 settimane»,
 * «oggi e ieri» - leggevano la prima pagina dello storico, dieci righe, e la filtravano per data. Per
 * chi si allena sei volte a settimana «quattro settimane di abitudini» uscivano da dieci giorni.
 * Qui ventuno sedute, una al giorno: la finestra di sette ne rende sette, il tetto e' un tetto e non
 * una finestra, e l'atleta accanto non vede niente.
 */
@SpringBootTest
@RequiresDocker
class AWindowOfDaysIsReadByDateIT extends DatabaseIntegrationTestBase {

    private static final int SESSIONS = 21;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TrainingHistoryRepository history;

    @Test
    @DisplayName("ventuno sedute, una al giorno: la finestra di sette giorni ne rende sette, le piu' recenti")
    void theWindowIsTheDate() {
        UUID athlete = ItUsers.insert(jdbc, "finestra-per-data");
        UUID neighbour = ItUsers.insert(jdbc, "finestra-vicino");
        Instant now = Instant.now();
        for (int i = 0; i < SESSIONS; i++) {
            gymSession(athlete, now.minus(Duration.ofDays(i)).minus(Duration.ofHours(1)));
            gymSession(neighbour, now.minus(Duration.ofDays(i)).minus(Duration.ofHours(1)));
        }
        Instant from = now.minus(Duration.ofDays(7));

        List<HistoryRow> week = history.findSince(athlete, from, 50);
        assertThat(week).hasSize(7);
        assertThat(week.get(0).when()).isAfter(week.get(6).when());
        assertThat(week).allSatisfy(row -> assertThat(row.when()).isAfterOrEqualTo(from));

        // Il tetto e' un tetto: con tre, le tre piu' recenti.
        assertThat(history.findSince(athlete, from, 3)).hasSize(3)
                .extracting(HistoryRow::when).isEqualTo(week.subList(0, 3).stream().map(HistoryRow::when).toList());

        // La pagina da dieci, che prima faceva da finestra, non vede le ventuno.
        assertThat(history.findSince(athlete, now.minus(Duration.ofDays(28)), 80)).hasSize(SESSIONS);
        assertThat(history.findPage(athlete, 10, 0)).hasSize(10);

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, neighbour);
    }

    private void gymSession(UUID athlete, Instant startedAt) {
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Gambe', ?, ?)",
                UUID.randomUUID(), athlete, Timestamp.from(startedAt), Timestamp.from(startedAt.plus(Duration.ofHours(1))));
    }
}
