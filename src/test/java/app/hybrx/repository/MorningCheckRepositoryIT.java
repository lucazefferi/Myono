package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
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
import app.hybrx.model.MorningCheckState;

/**
 * Il controllo del mattino (V183) su PostgreSQL: una riga per atleta e giorno, riscritta da una proposta nuova, chiusa
 * solo sulla proposta vista, e tolta dalla notte quando è vecchia.
 */
@SpringBootTest
@RequiresDocker
class MorningCheckRepositoryIT extends DatabaseIntegrationTestBase {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MorningCheckRepository repository;

    @Test
    @DisplayName("una proposta nuova sostituisce quella del giorno e la riapre; un altro atleta non la vede")
    void aNewProposalReplacesTheDay() {
        UUID athlete = ItUsers.insert(jdbc, "mattino-proposta");
        UUID other = ItUsers.insert(jdbc, "mattino-altro");
        repository.propose(athlete, TODAY, "aaaa", "<p>prima</p>");
        assertThat(repository.close(athlete, TODAY, "aaaa", MorningCheckState.KEPT)).isTrue();

        repository.propose(athlete, TODAY, "bbbb", "<p>dopo</p>");

        assertThat(repository.of(athlete, TODAY))
                .contains(new MorningCheckRepository.Stored("bbbb", "<p>dopo</p>", MorningCheckState.PROPOSED));
        assertThat(repository.of(other, TODAY)).isEmpty();
        assertThat(repository.of(athlete, TODAY.minusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("si chiude solo la proposta vista, e una volta sola; un altro atleta non chiude la mia")
    void closeOnlyWhatWasSeen() {
        UUID athlete = ItUsers.insert(jdbc, "mattino-chiudi");
        UUID other = ItUsers.insert(jdbc, "mattino-chiudi-altro");
        repository.propose(athlete, TODAY, "aaaa", "<p>perché</p>");

        assertThat(repository.close(athlete, TODAY, "zzzz", MorningCheckState.APPROVED)).isFalse();
        assertThat(repository.close(other, TODAY, "aaaa", MorningCheckState.APPROVED)).isFalse();
        assertThat(repository.close(athlete, TODAY, "aaaa", MorningCheckState.APPROVED)).isTrue();
        assertThat(repository.close(athlete, TODAY, "aaaa", MorningCheckState.KEPT)).isFalse();
        assertThat(repository.of(athlete, TODAY)).get().extracting(MorningCheckRepository.Stored::state)
                .isEqualTo(MorningCheckState.APPROVED);
    }

    @Test
    @DisplayName("la notte toglie a fette le righe prima del giorno detto, e lascia le altre")
    void theNightPurgesTheOldOnes() {
        UUID athlete = ItUsers.insert(jdbc, "mattino-notte");
        for (int days = 28; days <= 33; days++) {
            repository.propose(athlete, TODAY.minusDays(days), "aaaa", "<p>perché</p>");
        }
        LocalDate before = TODAY.minusDays(30);

        assertThat(repository.deleteOlderThan(before, 2)).isEqualTo(2);
        assertThat(repository.deleteOlderThan(before, 2)).isEqualTo(1);
        assertThat(repository.deleteOlderThan(before, 2)).isZero();
        assertThat(jdbc.queryForList("SELECT day FROM week_adaptations WHERE user_id = ? ORDER BY day", LocalDate.class,
                athlete)).containsExactly(TODAY.minusDays(30), TODAY.minusDays(29), TODAY.minusDays(28));
    }

    @Test
    @DisplayName("il database rifiuta uno stato che il server non scrive")
    void theDatabaseRefusesAnUnknownState() {
        UUID athlete = ItUsers.insert(jdbc, "mattino-stato");

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO week_adaptations (user_id, day, fingerprint, why, state) VALUES (?, ?, 'aaaa', 'x', 'STALE')", athlete,
                java.sql.Date.valueOf(TODAY))).isInstanceOf(DataIntegrityViolationException.class);
    }
}
