package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Un account nuovo nasce in Galassia (V259, Davide 28/11: «stile tema di default galassia»): il default della colonna, sul
 * PostgreSQL vero, e Bento resta un valore che il CHECK accetta, per chi lo sceglie dal profilo.
 */
@SpringBootTest
@RequiresDocker
class EveryoneStartsInGalassiaIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("un account nuovo è in Galassia, e Bento si può ancora scegliere")
    void aNewAccountIsInGalassia() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "galassia");
        assertThat(jdbc.queryForObject("SELECT preferred_style FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo("galassia");
        jdbc.update("UPDATE users SET preferred_style = 'bento' WHERE id = ?", athlete);
        assertThat(jdbc.queryForObject("SELECT preferred_style FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo("bento");
    }
}
