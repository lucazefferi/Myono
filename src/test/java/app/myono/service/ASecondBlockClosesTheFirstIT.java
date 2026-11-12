package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.RaceGoal;

/**
 * Aprire un blocco con un altro gia' aperto chiude il primo e apre il secondo, su PostgreSQL.
 *
 * <p><b>Era un 500.</b> {@link MacroCycleService#open} chiudeva il blocco aperto - un UPDATE che
 * resta in sospeso fino al flush - e salvava quello nuovo, un INSERT. Hibernate esegue gli INSERT
 * prima degli UPDATE, quindi al commit c'erano per un istante due blocchi {@code ACTIVE} e l'indice
 * parziale {@code uq_macro_cycles_one_active} rifiutava la transazione: {@code DataIntegrityViolation}
 * e una pagina d'errore. Dal foglio «Fissa una gara o un evento» ci si arriva in tre modi: il doppio
 * tocco su «Costruisci il programma» senza script, il tasto indietro dopo aver costruito (la pagina
 * torna con i passi 2 e 3), una seconda scheda aperta.
 *
 * <p>Su PostgreSQL e non con un repository finto: l'ordine delle istruzioni e l'indice parziale li ha
 * solo il database vero, e una prova con i finti era verde anche con il difetto.
 */
@SpringBootTest
@RequiresDocker
class ASecondBlockClosesTheFirstIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MacroCycleService cycles;

    @Test
    @DisplayName("il secondo blocco si apre e il primo resta chiuso, senza violare l'indice")
    void aSecondBlockOpensAndTheFirstIsClosed() {
        UUID athlete = ItUsers.insert(jdbc, "two-blocks");
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Rome"));

        assertThat(cycles.open(athlete, RaceGoal.MARATHON, today.plusWeeks(12), (short) 5, null,
                null, null, false)).isPresent();
        assertThat(cycles.open(athlete, RaceGoal.HALF_MARATHON, today.plusWeeks(10), (short) 4,
                null, null, null, false)).isPresent();

        assertThat(jdbc.queryForList(
                "SELECT status FROM macro_cycles WHERE user_id = ?",
                String.class, athlete))
                .as("uno chiuso come lasciato a meta' - la sua gara era ancora davanti - e uno aperto")
                .containsExactlyInAnyOrder("ABANDONED", "ACTIVE");
        assertThat(jdbc.queryForObject(
                "SELECT goal FROM macro_cycles WHERE user_id = ? AND status = 'ACTIVE'",
                String.class, athlete))
                .isEqualTo("HALF_MARATHON");
    }
}
