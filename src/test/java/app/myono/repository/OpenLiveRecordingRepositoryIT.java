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
import app.myono.repository.OpenLiveRecordingRepository.Open;

/**
 * La registrazione dal vivo che il telefono ha detto di avere aperta (V234) su PostgreSQL: una per atleta, quella di un
 * altro non si vede e non si toglie, e «Salva» o «Elimina» tolgono solo quella con la loro chiave.
 */
@SpringBootTest
@RequiresDocker
class OpenLiveRecordingRepositoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private OpenLiveRecordingRepository repository;

    @Test
    @DisplayName("una registrazione aperta per atleta: ridetta non raddoppia, una nuova prende il posto della vecchia")
    void onePerAthlete() {
        UUID athlete = ItUsers.insert(jdbc, "dal-vivo-aperta");
        UUID other = ItUsers.insert(jdbc, "dal-vivo-aperta-altro");
        Instant start = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID key = UUID.randomUUID();
        UUID session = UUID.randomUUID();

        repository.note(athlete, new Open(key, "OTHER", session, start));
        repository.note(athlete, new Open(key, "OTHER", session, start));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM open_live_recordings WHERE user_id = ?", Integer.class,
                athlete)).isEqualTo(1);
        assertThat(repository.of(athlete)).contains(new Open(key, "OTHER", session, start));
        assertThat(repository.of(other)).as("quella di un altro atleta non si vede").isEmpty();

        UUID next = UUID.randomUUID();
        repository.note(athlete, new Open(next, "RUNNING", null, start.plusSeconds(600)));
        assertThat(repository.of(athlete)).contains(new Open(next, "RUNNING", null, start.plusSeconds(600)));
    }

    @Test
    @DisplayName("salvata o eliminata se ne va, per la sua chiave e per il suo atleta")
    void forgottenByItsKey() {
        UUID athlete = ItUsers.insert(jdbc, "dal-vivo-chiusa");
        UUID other = ItUsers.insert(jdbc, "dal-vivo-chiusa-altro");
        Instant start = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID key = UUID.randomUUID();
        repository.note(athlete, new Open(key, "TRAIL", null, start));
        repository.note(other, new Open(key, "TRAIL", null, start));

        repository.forget(athlete, UUID.randomUUID());
        assertThat(repository.of(athlete)).as("un'altra chiave: quella aperta dopo resta").isPresent();

        repository.forget(athlete, key);
        assertThat(repository.of(athlete)).isEmpty();
        assertThat(repository.of(other)).as("la stessa chiave di un altro atleta resta").isPresent();
    }
}
