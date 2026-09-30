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
    @DisplayName("la settimana tipo e le settimane in cui si ripete, e un atleta non vede quelle dell'altro")
    void repeatedWeeks() {
        UUID athlete = ItUsers.insert(jdbc, "orari-tipo");
        UUID other = ItUsers.insert(jdbc, "orari-altro");
        LifestyleGrid typical = new LifestyleGrid("A".repeat(12) + ".".repeat(72));
        repository.saveSettings(athlete, "TIPO", typical);
        repository.replaceRepeatedWeeks(athlete, MONDAY, List.of(MONDAY, MONDAY.plusWeeks(1)));
        repository.replaceRepeatedWeeks(other, MONDAY, List.of(MONDAY.plusWeeks(3)));

        assertThat(repository.settings(athlete)).get().extracting(LifestyleRepository.Settings::typical).isEqualTo(typical);
        Map<LocalDate, LifestyleGrid> weeks = repository.weeks(athlete, MONDAY, MONDAY.plusWeeks(10));
        assertThat(weeks).containsOnlyKeys(MONDAY, MONDAY.plusWeeks(1));
        assertThat(weeks.get(MONDAY)).as("una settimana ripetuta non ha una griglia sua").isNull();

        repository.replaceRepeatedWeeks(athlete, MONDAY, List.of(MONDAY.plusWeeks(2)));
        assertThat(repository.weeks(athlete, MONDAY, MONDAY.plusWeeks(10))).as("da questa in poi, esattamente quelle scelte")
                .containsOnlyKeys(MONDAY.plusWeeks(2));
    }

    @Test
    @DisplayName("i turni: una griglia per settimana, una settimana vuota non e' una riga, e il modo si sovrascrive")
    void shiftWeeks() {
        UUID athlete = ItUsers.insert(jdbc, "orari-turni");
        LifestyleGrid nights = new LifestyleGrid(".".repeat(11) + "L" + ".".repeat(72));
        repository.saveShiftWeek(athlete, MONDAY, MONDAY.plusWeeks(1), nights);
        assertThat(repository.weeks(athlete, MONDAY, MONDAY.plusWeeks(5))).containsEntry(MONDAY.plusWeeks(1), nights);

        repository.saveShiftWeek(athlete, MONDAY, MONDAY.plusWeeks(1), LifestyleGrid.empty());
        assertThat(repository.weeks(athlete, MONDAY, MONDAY.plusWeeks(5))).isEmpty();

        repository.saveSettings(athlete, "TURNI", LifestyleGrid.empty());
        repository.saveSettings(athlete, "TIPO", LifestyleGrid.empty());
        assertThat(repository.settings(athlete)).get().extracting(LifestyleRepository.Settings::mode).isEqualTo("TIPO");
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
