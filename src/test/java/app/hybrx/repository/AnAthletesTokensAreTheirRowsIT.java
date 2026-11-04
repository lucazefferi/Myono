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
 * I token di un atleta sono le sue righe del registro, tutte le corsie, e nient'altro (S-251, 23/10): la somma che il
 * suo tetto in token legge, su un PostgreSQL vero.
 */
@SpringBootTest
@RequiresDocker
class AnAthletesTokensAreTheirRowsIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCallRepository calls;

    @Test
    @DisplayName("si sommano entrata e uscita di ogni corsia dell'atleta, e non quelle di un altro; e la barra in una lettura")
    void theTokensAreTheAthletesRows() {
        UUID athlete = ItUsers.insert(jdbc, "token-uno");
        UUID other = ItUsers.insert(jdbc, "token-due");
        Instant before = Instant.now().minusSeconds(60);
        spend(athlete, "chat", 1_000, 200);
        spend(athlete, AiBudgetGuard.UNCAPPED_PREFIX + "recall", 50, null);
        spend(athlete, AiBudgetGuard.CHECK_PREFIX + "chat", 300, 5);
        // Una chiamata fallita non ha token: conta zero, non rompe la somma.
        calls.save(new AiCall(UUID.randomUUID(), athlete, AiBudgetGuard.PHOTO_PREFIX + "chat"));
        calls.save(new AiCall(UUID.randomUUID(), athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run"));
        spend(other, "chat", 9_000, 900);

        // Le righe che leggono i secchi (04/11): solo le sue, in ordine di tempo, con i token di ognuna.
        var mine = calls.momentsFor(athlete, before);
        assertThat(mine).hasSize(5);
        assertThat(mine.stream().mapToLong(AiCallMoment::tokenCount).sum()).isEqualTo(1_555);
        assertThat(mine.stream().filter(AiCallMoment::isQuestion).count()).as("una domanda").isEqualTo(1);
        assertThat(mine).extracting(AiCallMoment::at).isSorted();
        assertThat(calls.momentsFor(athlete, Instant.now().plusSeconds(60))).isEmpty();
    }

    private void spend(UUID user, String feature, Integer in, Integer out) {
        UUID id = UUID.randomUUID();
        calls.save(new AiCall(id, user, feature));
        calls.recordSpend(id, in, out, 0, "modello-finto");
    }
}
