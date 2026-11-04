package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.AiCall;
import app.hybrx.service.AiBudgetGuard;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Le domande dell'atleta sono le righe del registro che non nominano una corsia, su un PostgreSQL vero.
 *
 * <p><b>Scan S-113.</b> Il conteggio escludeva quattro corsie per nome, una per parametro; la quinta,
 * quella del lavoro che nessuno ha chiesto, era il momento di cambiare forma: ora è una condizione
 * sola, «niente due punti», e la regola che solo una corsia ne ha uno la tiene
 * {@code AiBudgetGuard.recordCall}. Una query provata contro un mock non è provata: questa gira qui.
 */
@SpringBootTest
@RequiresDocker
class TheAthletesQuestionsAreTheRowsWithoutALaneIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCallRepository calls;

    @Test
    @DisplayName("una riga per corsia e due domande: le domande sono due, e la notte si conta a parte")
    void theQuestionsAreTheRowsWithoutALane() {
        UUID athlete = ItUsers.insert(jdbc, "corsie");
        Instant before = Instant.now().minusSeconds(60);
        long platformBefore = calls.countCappedAcrossAllUsers(before,
                AiBudgetGuard.UNCAPPED_PREFIX + "%", AiBudgetGuard.CHECK_PREFIX + "%");
        for (String feature : new String[] {"chat", "meal-estimate", AiBudgetGuard.CHECK_PREFIX + "chat",
                AiBudgetGuard.UNCAPPED_PREFIX + "write", AiBudgetGuard.ADVICE_PREFIX + "box-run",
                AiBudgetGuard.PHOTO_PREFIX + "chat", AiBudgetGuard.NOTES_PREFIX + "self-report",
                AiBudgetGuard.SERVICE_PREFIX + "insight"}) {
            calls.save(new AiCall(UUID.randomUUID(), athlete, feature));
        }

        assertThat(calls.momentsFor(athlete, before).stream().filter(AiCallMoment::isQuestion).count()).isEqualTo(2);
        // Il secondo controllo (§13.10) non è una domanda e non conta nel tetto della piattaforma:
        // sette righe nuove, e il tetto ne vede sei, tutte tranne l'embedding e il controllo.
        assertThat(calls.countCappedAcrossAllUsers(before,
                AiBudgetGuard.UNCAPPED_PREFIX + "%", AiBudgetGuard.CHECK_PREFIX + "%") - platformBefore)
                .isEqualTo(6);
        assertThat(calls.countWithPrefixAcrossAllUsers(before, AiBudgetGuard.SERVICE_PREFIX + "%"))
                .isGreaterThanOrEqualTo(1);
        assertThat(calls.countWithPrefixFor(athlete, before, AiBudgetGuard.SERVICE_PREFIX + "%")).isEqualTo(1);
    }
}
