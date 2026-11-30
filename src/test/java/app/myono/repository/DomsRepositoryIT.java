package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.SorenessArea;

/**
 * I DOMS come voce loro (30/11, V267, DA-FARE §115 E) su PostgreSQL: una riga per zona, la chat ne scrive una, il check-up le
 * sostituisce tutte, e ogni lettura e scrittura dentro l'atleta.
 */
@SpringBootTest
@RequiresDocker
class DomsRepositoryIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MON = LocalDate.of(2026, 11, 30);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DomsRepository doms;

    @Test
    @DisplayName("la chat scrive una zona; il check-up le sostituisce tutte, e da 1 le toglie; l'altra atleta non si tocca")
    void theCheckUpReplacesThemAll() {
        UUID athlete = ItUsers.insert(jdbc, "doms");
        UUID other = ItUsers.insert(jdbc, "doms-altrui");
        doms.set(athlete, SorenessArea.CHEST, 4, MON);
        doms.set(athlete, SorenessArea.CHEST, 3, MON.plusDays(1));
        doms.set(other, SorenessArea.LEGS, 5, MON);

        assertThat(doms.openFor(athlete)).containsExactly(new DomsRepository.Doms(SorenessArea.CHEST, 3, MON.plusDays(1)));

        doms.replaceAll(athlete, Set.of(SorenessArea.LEGS, SorenessArea.CALVES), 4, MON.plusDays(2));
        assertThat(doms.openFor(athlete)).extracting(DomsRepository.Doms::area)
                .containsExactlyInAnyOrder(SorenessArea.LEGS, SorenessArea.CALVES);

        doms.replaceAll(athlete, Set.of(SorenessArea.LEGS), 1, MON.plusDays(3));
        assertThat(doms.openFor(athlete)).as("un check-up senza DOMS li toglie").isEmpty();
        assertThat(doms.openFor(other)).hasSize(1);
    }
}
