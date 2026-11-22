package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.AiCall;
import app.myono.service.AiBudgetGuard;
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
        // Una chiamata in volo o fallita non ha token: arriva null, non zero, e il tetto la conta alla stima (14/11).
        calls.save(new AiCall(UUID.randomUUID(), athlete, AiBudgetGuard.PHOTO_PREFIX + "chat"));
        calls.save(new AiCall(UUID.randomUUID(), athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run"));
        spend(other, "chat", 9_000, 900);

        // Le righe che leggono i secchi (04/11): solo le sue, in ordine di tempo, con i token di ognuna.
        var mine = calls.momentsFor(athlete, before);
        assertThat(mine).hasSize(5);
        assertThat(mine.stream().filter(one -> one.tokens() != null).mapToLong(AiCallMoment::tokens).sum())
                .isEqualTo(1_555);
        assertThat(mine.stream().filter(one -> one.tokens() == null).map(AiCallMoment::feature))
                .containsExactlyInAnyOrder(AiBudgetGuard.PHOTO_PREFIX + "chat", AiBudgetGuard.ADVICE_PREFIX + "box-run");
        assertThat(mine.stream().filter(AiCallMoment::isQuestion).count()).as("una domanda").isEqualTo(1);
        assertThat(mine).extracting(AiCallMoment::at).isSorted();
        assertThat(calls.momentsFor(athlete, Instant.now().plusSeconds(60))).isEmpty();
    }

    /**
     * La somma della piattaforma per funzione (14/11): i token scritti, e a parte le righe che non ne hanno, che il tetto
     * conta alla stima. I token veri prendono il posto della stima; una chiamata fallita la tiene finché può essere in volo,
     * e dopo non pesa più; una risposta senza l'uso, che ha il modello, la tiene sempre (revisione del 22/11: è stata
     * pagata, e fino ad allora dopo il volo pesava zero).
     */
    @Test
    @DisplayName("la somma della piattaforma separa i token scritti dalle righe che li aspettano, e i veri prendono il posto")
    void thePlatformSeesTheRowsWithoutTokens() {
        UUID athlete = ItUsers.insert(jdbc, "token-tre");
        Instant before = Instant.now().minusSeconds(60);
        String feature = "it-" + UUID.randomUUID().toString().substring(0, 8);
        UUID answered = UUID.randomUUID();
        UUID failed = UUID.randomUUID();
        UUID noUsage = UUID.randomUUID();
        calls.save(new AiCall(answered, athlete, feature));
        calls.save(new AiCall(failed, athlete, feature));
        calls.save(new AiCall(noUsage, athlete, feature));

        assertThat(rowOf(feature, before)).as("tre in volo").containsExactly(0L, 3L);
        calls.recordSpend(answered, 1_000, 250, 0, "modello-finto");
        calls.recordSpend(noUsage, null, null, null, "modello-finto");

        assertThat(rowOf(feature, before)).as("la finita conta i suoi; la fallita e quella senza uso aspettano ancora")
                .containsExactly(1_250L, 2L);
        assertThat(calls.momentsFor(athlete, before)).extracting(AiCallMoment::tokens)
                .containsExactlyInAnyOrder(1_250L, null, null);
        assertThat(rowOf(feature, before, Instant.now().plusSeconds(1)))
                .as("passato il tempo del volo, la fallita non aspetta più; quella con il modello e senza uso sì")
                .containsExactly(1_250L, 1L);
    }

    private java.util.List<Long> rowOf(String feature, Instant since) {
        return rowOf(feature, since, since);
    }

    private java.util.List<Long> rowOf(String feature, Instant since, Instant inFlightSince) {
        return calls.tokensByFeatureSince(since, inFlightSince).stream().filter(row -> feature.equals(row.getFeature()))
                .map(row -> java.util.List.of(row.getSpent(), row.getUnanswered())).findFirst().orElseThrow();
    }

    private void spend(UUID user, String feature, Integer in, Integer out) {
        UUID id = UUID.randomUUID();
        calls.save(new AiCall(id, user, feature));
        calls.recordSpend(id, in, out, 0, "modello-finto");
    }
}
