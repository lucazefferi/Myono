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

        assertThat(calls.sumTokensFor(athlete, before)).isEqualTo(1_555);
        assertThat(calls.sumTokensFor(athlete, Instant.now().plusSeconds(60))).isZero();
        // E i tre numeri della barra in una lettura sola: una domanda, un commento, gli stessi token.
        assertThat(calls.spentFor(athlete, before, AiBudgetGuard.ADVICE_PREFIX + "%"))
                .isEqualTo(new AthleteAiSpend(1L, 1L, 1_555L));
        assertThat(calls.spentFor(athlete, Instant.now().plusSeconds(60), AiBudgetGuard.ADVICE_PREFIX + "%"))
                .as("nessuna riga: zeri, non null").isEqualTo(new AthleteAiSpend(0L, 0L, 0L));
    }

    private void spend(UUID user, String feature, Integer in, Integer out) {
        UUID id = UUID.randomUUID();
        calls.save(new AiCall(id, user, feature));
        calls.recordSpend(id, in, out, 0, "modello-finto");
    }
}
