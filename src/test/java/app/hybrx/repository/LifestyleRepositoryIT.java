package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import app.hybrx.dto.LifestyleGrid;

/**
 * Gli orari (V126) su PostgreSQL: la settimana tipo, le settimane ripetute, quelle dei turni, un atleta che non vede quelle di un
 * altro, e il database che rifiuta quello che il server non manderebbe mai.
 */
@SpringBootTest
@RequiresDocker
class LifestyleRepositoryIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LifestyleRepository repository;

    @Test
    @DisplayName("una griglia per settimana, un atleta non vede quelle dell'altro, e una griglia vuota toglie la settimana")
    void weeks() {
        UUID athlete = ItUsers.insert(jdbc, "orari-settimane");
        UUID other = ItUsers.insert(jdbc, "orari-altro");
        LifestyleGrid mornings = new LifestyleGrid("L".repeat(12) + ".".repeat(72));
        repository.saveWeeks(athlete, List.of(MONDAY, MONDAY.plusWeeks(1)), mornings);
        repository.saveWeeks(other, List.of(MONDAY.plusWeeks(3)), mornings);

        Map<LocalDate, LifestyleGrid> weeks = repository.weeks(athlete, MONDAY, MONDAY.plusWeeks(10));
        assertThat(weeks).containsOnlyKeys(MONDAY, MONDAY.plusWeeks(1)).containsEntry(MONDAY, mornings);

        LifestyleGrid nights = new LifestyleGrid(".".repeat(11) + "L" + ".".repeat(72));
        repository.saveWeeks(athlete, List.of(MONDAY.plusWeeks(1)), nights);
        assertThat(repository.weeks(athlete, MONDAY, MONDAY.plusWeeks(10))).as("la stessa settimana si sovrascrive")
                .containsEntry(MONDAY.plusWeeks(1), nights);

        repository.saveWeeks(athlete, List.of(MONDAY), LifestyleGrid.empty());
        assertThat(repository.weeks(athlete, MONDAY, MONDAY.plusWeeks(10))).containsOnlyKeys(MONDAY.plusWeeks(1));
    }

    @Test
    @DisplayName("il modo si scrive da solo o con la settimana tipo, e da solo non la tocca")
    void modeAndTypical() {
        UUID athlete = ItUsers.insert(jdbc, "orari-modo");
        LifestyleGrid typical = new LifestyleGrid("A".repeat(12) + ".".repeat(72));
        repository.saveMode(athlete, "TURNI");
        assertThat(repository.settings(athlete)).get().extracting(LifestyleRepository.Settings::typical).isEqualTo(LifestyleGrid.empty());
        repository.saveSettings(athlete, "TIPO", typical);
        repository.saveMode(athlete, "TURNI");
        assertThat(repository.settings(athlete)).get().satisfies(s -> {
            assertThat(s.mode()).isEqualTo("TURNI");
            assertThat(s.typical()).isEqualTo(typical);
        });
    }

    @Test
    @DisplayName("il database rifiuta una griglia che non e' di 84 caratteri fra . A L, e una settimana che non comincia di lunedi'")
    void theDatabaseRefusesWhatTheServerNeverSends() {
        UUID athlete = ItUsers.insert(jdbc, "orari-rifiuti");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO athlete_lifestyle (user_id, typical_grid) VALUES (?, ?)", athlete, "X".repeat(84)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO athlete_lifestyle_weeks (user_id, week_start) VALUES (?, ?)", athlete,
                java.sql.Date.valueOf(MONDAY.plusDays(1)))).isInstanceOf(DataIntegrityViolationException.class);
    }
}
