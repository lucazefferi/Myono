package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * I segni dei messaggi che il coach scrive da solo (V206) su PostgreSQL: un motivo e il suo soggetto si prendono una volta
 * per atleta, e la notte toglie quelli vecchi.
 */
@SpringBootTest
@RequiresDocker
class CoachNudgeRepositoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private CoachNudgeRepository repository;

    @Test
    @DisplayName("lo stesso motivo una volta sola; un altro soggetto, un altro motivo o un altro atleta sono nuovi")
    void once() {
        UUID athlete = ItUsers.insert(jdbc, "coach-scrive");
        UUID other = ItUsers.insert(jdbc, "coach-scrive-altro");

        assertThat(repository.claim(athlete, "FUEL_FOR_TODAY", "2026-11-05")).isTrue();
        assertThat(repository.claim(athlete, "FUEL_FOR_TODAY", "2026-11-05")).isFalse();
        assertThat(repository.claim(athlete, "FUEL_FOR_TODAY", "2026-11-06")).isTrue();
        assertThat(repository.claim(athlete, "NO_MEAL_YET", "2026-11-05")).isTrue();
        assertThat(repository.claim(other, "FUEL_FOR_TODAY", "2026-11-05")).isTrue();
    }

    /** Una query sola per i soggetti dei dovuti di «com'è adesso?» (16/11, la revisione: era una per riga). */
    @Test
    @DisplayName("quali soggetti sono presi, in una query: solo di quell'atleta e di quel motivo")
    void takenAmongInOneQuery() {
        UUID athlete = ItUsers.insert(jdbc, "coach-chiede");
        UUID other = ItUsers.insert(jdbc, "coach-chiede-altro");
        repository.claim(athlete, "PAIN_CHECK", "dolore:HAMSTRINGS:LEFT:2026-11-14:1");
        repository.claim(athlete, "TEST_RESULT", "infortunio:x:7:1");
        repository.claim(other, "PAIN_CHECK", "infortunio:x:7:1");

        assertThat(repository.takenAmong(athlete, "PAIN_CHECK", java.util.List.of(
                "dolore:HAMSTRINGS:LEFT:2026-11-14:1", "infortunio:x:7:1", "giorno:2026-11-16")))
                .containsExactly("dolore:HAMSTRINGS:LEFT:2026-11-14:1");
        assertThat(repository.takenAmong(athlete, "PAIN_CHECK", java.util.List.of())).isEmpty();
    }

    @Test
    @DisplayName("la notte toglie i segni più vecchi, e lascia quelli recenti")
    void theNightForgets() {
        UUID athlete = ItUsers.insert(jdbc, "coach-scrive-notte");
        repository.claim(athlete, "TEST_RESULT", "vecchio");
        repository.claim(athlete, "TEST_RESULT", "nuovo");
        jdbc.update("UPDATE coach_nudges SET created_at = now() - interval '40 days' WHERE user_id = ? AND subject = 'vecchio'",
                athlete);

        int removed = repository.deleteOlderThan(Instant.now().minus(30, ChronoUnit.DAYS), 100);

        assertThat(removed).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForList("SELECT subject FROM coach_nudges WHERE user_id = ?", String.class, athlete))
                .containsExactly("nuovo");
    }
}
