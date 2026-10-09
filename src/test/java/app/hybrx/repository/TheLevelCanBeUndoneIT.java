package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.AthleteDiscipline.Level;
import app.hybrx.model.SportType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Scan S-148: un livello si toglie dalla pagina che lo chiede.
 *
 * <p>Le pagine che scrivono le discipline chiedono ognuna una parte diversa: il primo accesso chiede il
 * livello, gli obiettivi niente. Per non cancellare quello che una pagina non chiede, un campo vuoto
 * ricadeva sempre sul valore salvato - anche sulla pagina che lo chiede: svuotare anni, passi e massimali
 * lasciava quelli di prima. Chi salva dice cosa la sua pagina ha chiesto, e lì il vuoto vuol dire vuoto.
 *
 * <p>Provava anche l'abbinamento fra due discipline («Giorno suo»): la pagina che lo chiedeva è andata il
 * 09/10 (L7) e la colonna con V153.
 */
@SpringBootTest
@RequiresDocker
class TheLevelCanBeUndoneIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 21);
    private static final Level DECLARED = new Level(5, 270, 300, null, null);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserDisciplineRepository disciplines;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = app.hybrx.ItUsers.insert(jdbc, "level-" + UUID.randomUUID());
    }

    private static List<AthleteDiscipline> runningWith(Level level) {
        return List.of(new AthleteDiscipline(SportType.RUNNING, null, 3, level),
                new AthleteDiscipline(SportType.STRENGTH, null, 2, Level.NOTHING_DECLARED));
    }

    private AthleteDiscipline running() {
        return disciplines.findFor(athlete).stream()
                .filter(one -> one.sport() == SportType.RUNNING)
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("svuotare il livello dove lo si chiede lo svuota; dove non lo si chiede resta")
    void aLevelIsClearedWhereItIsAsked() {
        disciplines.replaceAll(athlete, runningWith(DECLARED), MONDAY,
                AthleteDiscipline.Asked.LEVEL);
        disciplines.replaceAll(athlete, runningWith(Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.NOTHING);
        assertThat(running().level()).as("gli obiettivi non lo chiedono: resta").isEqualTo(DECLARED);

        disciplines.replaceAll(athlete, runningWith(Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.LEVEL);
        assertThat(running().level().saysAnything()).as("il primo accesso lo chiede, e vuoto è vuoto")
                .isFalse();
    }
}
