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
 * Un account nuovo nasce in Bento (V294, Luca 16/12: «imposta bento come stile predefinito per tutti»): il default della
 * colonna, sul PostgreSQL vero, e Galassia resta un valore che il CHECK accetta, per chi lo sceglie dal profilo. Dal 28/11 al
 * 16/12 nasceva in Galassia (V260).
 */
@SpringBootTest
@RequiresDocker
class EveryoneStartsInBentoIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("un account nuovo è in Bento, e Galassia si può ancora scegliere")
    void aNewAccountIsInBento() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "bento");
        assertThat(jdbc.queryForObject("SELECT preferred_style FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo("bento");
        jdbc.update("UPDATE users SET preferred_style = 'galassia' WHERE id = ?", athlete);
        assertThat(jdbc.queryForObject("SELECT preferred_style FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo("galassia");
    }
}
