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
import app.hybrx.model.BodyArea;

/**
 * I dolori detti alla chat (V143) su PostgreSQL: una riga per zona e lato, il primo giorno tenuto quando il numero
 * cambia, e ogni lettura e cancellazione dentro l'atleta.
 */
@SpringBootTest
@RequiresDocker
class PainReportRepositoryIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MON = LocalDate.of(2026, 10, 5);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PainReportRepository pains;

    @Test
    @DisplayName("un secondo numero per la stessa zona e lo stesso lato aggiorna la riga e tiene il primo giorno")
    void aNewNumberKeepsTheFirstDay() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-due-volte");

        pains.save(athlete, BodyArea.CALF, BodyArea.Side.RIGHT, 4, MON);
        pains.save(athlete, BodyArea.CALF, BodyArea.Side.RIGHT, 6, MON.plusDays(2));
        pains.save(athlete, BodyArea.CALF, BodyArea.Side.LEFT, 3, MON.plusDays(2));

        assertThat(pains.openFor(athlete)).hasSize(2);
        assertThat(pains.intensityOf(athlete, BodyArea.CALF, BodyArea.Side.RIGHT)).contains(6);
        assertThat(pains.openFor(athlete)).filteredOn(pain -> pain.side() == BodyArea.Side.RIGHT)
                .singleElement().satisfies(pain -> assertThat(pain.startedOn()).isEqualTo(MON));
    }

    @Test
    @DisplayName("un'altra atleta non legge e non cancella i dolori di questa")
    void anotherAthleteNeitherReadsNorForgets() {
        UUID mine = ItUsers.insert(jdbc, "dolore-mio");
        UUID theirs = ItUsers.insert(jdbc, "dolore-suo");
        pains.save(mine, BodyArea.KNEE, BodyArea.Side.NONE, 5, MON);

        pains.forget(theirs, BodyArea.KNEE, BodyArea.Side.NONE);

        assertThat(pains.openFor(theirs)).isEmpty();
        assertThat(pains.intensityOf(theirs, BodyArea.KNEE, BodyArea.Side.NONE)).isEmpty();
        assertThat(pains.openFor(mine)).hasSize(1);

        pains.forget(mine, BodyArea.KNEE, BodyArea.Side.NONE);
        assertThat(pains.openFor(mine)).isEmpty();
    }

    @Test
    @DisplayName("lo 0 e l'11 non si scrivono: lo 0 vuol dire passato, e cancella")
    void theNumberStaysInItsRange() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-fuori-scala");

        assertThatThrownBy(() -> pains.save(athlete, BodyArea.WRIST, BodyArea.Side.LEFT, 0, MON))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> pains.save(athlete, BodyArea.WRIST, BodyArea.Side.LEFT, 11, MON))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * La proposta della home si segna senza spostare l'ultimo numero (V147): l'ultimo numero era {@code updated_at}, e
     * il trigger di tutte le tabelle lo sposta a ogni UPDATE - segnare la proposta avrebbe spostato «Come va?».
     */
    @Test
    @DisplayName("la proposta della home si segna senza spostare l'ultimo numero; un numero nuovo lo sposta")
    void theHomeProposalKeepsTheLastNumber() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-proposto");
        UUID theirs = ItUsers.insert(jdbc, "dolore-proposto-altrui");
        pains.save(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT, 5, MON);
        pains.save(theirs, BodyArea.KNEE, BodyArea.Side.RIGHT, 5, MON);
        jdbc.update("UPDATE pain_reports SET rated_at = now() - interval '1 day' WHERE user_id = ?", athlete);
        java.time.Instant rated = pains.openFor(athlete).get(0).ratedAt();
        java.time.Instant at = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);

        pains.addedProposed(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT, at);

        PainReportRepository.PainReport read = pains.openFor(athlete).get(0);
        assertThat(read.ratedAt()).as("«Come va?» non si sposta").isEqualTo(rated);
        assertThat(read.addedProposedAt()).isEqualTo(at);
        assertThat(read.addedSince()).isEqualTo(at);
        assertThat(pains.openFor(theirs).get(0).addedProposedAt()).as("il dolore di un'altra atleta").isNull();

        pains.save(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT, 6, MON.plusDays(1));
        assertThat(pains.openFor(athlete).get(0).ratedAt()).as("un numero nuovo sì").isAfter(rated);
    }
}
