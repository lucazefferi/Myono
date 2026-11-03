package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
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
 * V199: le note dei test ancora da fare prendono il protocollo nuovo (03/11, Luca: «nello sport nulla deve restare ambiguo,
 * sopratutto in un test che deve dare valori misurabili»). La migrazione è già girata all'avvio: qui si rifà il suo SQL
 * sulle righe della prova - la seduta e la data «Test» di oggi, il perché del giorno in coda che resta, una seduta
 * passata e una nota scritta dall'atleta che non si toccano.
 */
@SpringBootTest
@RequiresDocker
class ATestNoteSaysWhatToDoIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final String OLD_RUN = "Test · 5 km cronometrati · 15' di riscaldamento con 3 allunghi, poi a tutta ma"
            + " regolare. Segna il tempo: è il riferimento del piano, all'inizio e alla fine.";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("il test dei 5 km di oggi dice riscaldamento, prova e cosa si scrive; il passato e le note dell'atleta restano")
    void theOldRunTestTakesTheNewWords() throws Exception {
        LocalDate today = LocalDate.now(ROME);
        UUID athlete = ItUsers.insert(jdbc, "v199");
        UUID todays = planned(athlete, today, "PLANNED", OLD_RUN + " Prima del riposo.");
        UUID past = planned(athlete, today.minusDays(3), "PLANNED", OLD_RUN);
        UUID mine = planned(athlete, today, "PLANNED", "Test · il mio giro del lago");
        UUID date = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title, note) VALUES (?, ?, ?, 'TEST', ?, ?)",
                date, athlete, today, "Test dei 5 km", OLD_RUN);

        jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V199__a_test_says_exactly_what_to_do.sql"),
                StandardCharsets.UTF_8).replaceFirst("SET LOCAL lock_timeout = '5s';", ""));

        assertThat(note(todays)).startsWith("Test · 5 km cronometrati · Riscaldamento: 15′ lenti")
                .contains("corri 5 km in piano").contains("Scrivi solo il tempo dei 5 km.")
                .endsWith(" Prima del riposo.");
        assertThat(jdbc.queryForObject("SELECT note FROM athlete_events WHERE id = ?", String.class, date))
                .contains("fermalo ai 5 km");
        assertThat(note(past)).as("il passato non si riscrive").isEqualTo(OLD_RUN);
        assertThat(note(mine)).isEqualTo("Test · il mio giro del lago");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private String note(UUID session) {
        return jdbc.queryForObject("SELECT note FROM planned_sessions WHERE id = ?", String.class, session);
    }

    private UUID planned(UUID athlete, LocalDate day, String status, String note) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, note) VALUES (?, ?, 'RUNNING', ?, ?, ?)",
                id, athlete, java.sql.Date.valueOf(day), status, note);
        return id;
    }
}
