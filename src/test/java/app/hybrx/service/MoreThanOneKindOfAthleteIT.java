package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.AthleteType;

/**
 * «Che atleta sei» con più spunte, su PostgreSQL (Luca, 03/10: <i>«la possibilità di spuntare più discipline
 * contemporaneamente»</i>; V128).
 *
 * <p>L'array {@code users.athlete_types} lo scrive e lo legge Hibernate ({@code @JdbcTypeCode(ARRAY)}), che con
 * {@code ddl-auto=validate} deve anche riconoscerlo come la colonna giusta: lo si guarda qui e non con i mock,
 * perché i mock non hanno né la colonna né il vincolo. E il servizio distingue «nessuna spunta» (le toglie) da
 * «non chiesto» (le lascia), sul dato vero.
 */
@SpringBootTest
@RequiresDocker
class MoreThanOneKindOfAthleteIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserService users;

    @Test
    @DisplayName("le spunte si scrivono una volta ciascuna, nell'ordine dell'elenco, e tornano nel profilo")
    void theTicksLandAndComeBack() {
        UUID athlete = ItUsers.insert(jdbc, "piu-tipi");

        users.updateProfile(athlete, ticks("runner,hybrid,runner,campione"), List.of("athleteTypes"));

        assertThat(stored(athlete)).isEqualTo("{hybrid,runner}");
        assertThat(users.getProfile(athlete).athleteTypes()).containsExactly(AthleteType.HYBRID, AthleteType.RUNNER);
    }

    @Test
    @DisplayName("nessuna spunta le toglie; un modulo senza le caselle non le tocca")
    void noTickClearsAndNotAskedKeeps() {
        UUID athlete = ItUsers.insert(jdbc, "piu-tipi-vuoto");
        users.updateProfile(athlete, ticks("powerlifter"), List.of("athleteTypes"));

        users.updateProfile(athlete, ticks(null), List.of("athleteTypes"));
        assertThat(stored(athlete)).as("non chiesto").isEqualTo("{powerlifter}");

        users.updateProfile(athlete, ticks(""), List.of("athleteTypes"));
        assertThat(stored(athlete)).as("nessuna spunta").isEqualTo("{}");
        assertThat(users.getProfile(athlete).athleteTypes()).isEmpty();
    }

    @Test
    @DisplayName("il vincolo rifiuta una parola che non è dell'elenco, e la colonna di prima non c'è più")
    void theDatabaseKeepsTheList() {
        UUID athlete = ItUsers.insert(jdbc, "piu-tipi-vincolo");

        assertThatThrownBy(() -> jdbc.update("UPDATE users SET athlete_types = '{hybrid,campione}' WHERE id = ?",
                athlete)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                 WHERE table_name = 'users' AND column_name = 'athlete_type'""", Integer.class)).isZero();
    }

    private static ProfileForm ticks(String joined) {
        ProfileForm form = new ProfileForm();
        form.setAthleteTypes(joined);
        return form;
    }

    private String stored(UUID athlete) {
        return jdbc.queryForObject("SELECT athlete_types::text FROM users WHERE id = ?", String.class, athlete);
    }
}
