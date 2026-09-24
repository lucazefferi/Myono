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
 * Scan S-148: un abbinamento e un livello si tolgono dalla pagina che li chiede.
 *
 * <p>Tre pagine scrivono le discipline e ognuna chiede una parte diversa: la settimana chiede con
 * quale disciplina se ne condivide il giorno, il primo accesso chiede il livello, gli obiettivi
 * nessuno dei due. Per non cancellare quello che una pagina non chiede, un campo vuoto ricadeva
 * sempre sul valore salvato - anche sulla pagina che lo chiede: «Giorno suo» non toglieva più un
 * abbinamento, e svuotare anni, passi e massimali lasciava quelli di prima. Chi salva dice cosa la
 * sua pagina ha chiesto, e lì il vuoto vuol dire vuoto.
 */
@SpringBootTest
@RequiresDocker
class ThePairingAndTheLevelCanBeUndoneIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 21);
    private static final Level DECLARED = new Level(5, 270, 300, null, null);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserDisciplineRepository disciplines;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = app.hybrx.ItUsers.insert(jdbc, "pair-" + UUID.randomUUID());
    }

    private static List<AthleteDiscipline> runningWith(SportType partner, Level level) {
        return List.of(new AthleteDiscipline(SportType.RUNNING, null, 3, partner, level),
                new AthleteDiscipline(SportType.STRENGTH, null, 2, null, Level.NOTHING_DECLARED));
    }

    private AthleteDiscipline running() {
        return disciplines.findFor(athlete).stream()
                .filter(one -> one.sport() == SportType.RUNNING)
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("«giorno suo» sulla pagina della settimana toglie l'abbinamento; gli obiettivi no")
    void aPairingIsUndoneWhereItIsAsked() {
        disciplines.replaceAll(athlete, runningWith(SportType.STRENGTH, Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.PAIRING);
        disciplines.replaceAll(athlete, runningWith(null, Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.NOTHING);
        assertThat(running().sameDayAs()).as("la pagina degli obiettivi non lo chiede: resta")
                .isEqualTo(SportType.STRENGTH);

        disciplines.replaceAll(athlete, runningWith(null, Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.PAIRING);
        assertThat(running().sameDayAs()).as("la settimana lo chiede, e «giorno suo» lo toglie")
                .isNull();
    }

    /**
     * E un abbinamento verso una disciplina tolta cade da solo, qualunque pagina salvi.
     *
     * <p>Era una prova che leggeva il sorgente di {@code replaceAll} cercando la riga del filtro
     * ({@code SameDayPairingTest}): verde sulla frase, anche il giorno in cui la frase non fa più
     * quello che dice. Qui si esegue.
     */
    @Test
    @DisplayName("un abbinamento verso una disciplina non più scelta cade, anche dagli obiettivi")
    void aPairingWithADroppedDisciplineFalls() {
        disciplines.replaceAll(athlete, runningWith(SportType.STRENGTH, Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.PAIRING);
        disciplines.replaceAll(athlete,
                List.of(new AthleteDiscipline(SportType.RUNNING, null, 3, null, Level.NOTHING_DECLARED)),
                MONDAY, AthleteDiscipline.Asked.NOTHING);

        assertThat(running().sameDayAs()).as("la palestra non c'è più: la freccia non punta a niente")
                .isNull();
    }

    @Test
    @DisplayName("svuotare il livello dove lo si chiede lo svuota; dove non lo si chiede resta")
    void aLevelIsClearedWhereItIsAsked() {
        disciplines.replaceAll(athlete, runningWith(null, DECLARED), MONDAY,
                AthleteDiscipline.Asked.LEVEL);
        disciplines.replaceAll(athlete, runningWith(null, Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.NOTHING);
        assertThat(running().level()).as("gli obiettivi non lo chiedono: resta").isEqualTo(DECLARED);

        disciplines.replaceAll(athlete, runningWith(null, Level.NOTHING_DECLARED), MONDAY,
                AthleteDiscipline.Asked.LEVEL);
        assertThat(running().level().saysAnything()).as("il primo accesso lo chiede, e vuoto è vuoto")
                .isFalse();
    }
}
