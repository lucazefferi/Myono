package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.PlanInForce;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;

/**
 * La prova di 14 giorni su PostgreSQL (V245; DECISIONI 2026-11-22 (10), punto 3): l'UPDATE che la fa partire è uno solo e
 * condizionato, e la migrazione dà la prova agli account nuovi e non agli iscritti di prima.
 *
 * <p>Su un repository finto ({@code AthletePlansTest}) si prova chi chiede l'avvio e quando; qui che l'istruzione faccia
 * quello che dice: solo un account attivo che la aspetta, una volta anche con due richieste insieme, mai di nuovo, e che
 * un salvataggio dell'account letto prima non la cancelli.
 */
@SpringBootTest
@RequiresDocker
class TheTrialStartsOnceIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserAccountRepository users;
    @Autowired private AthletePlans plans;
    @Autowired private PlatformTransactionManager transactions;

    private Instant trialEndsAt(UUID id) {
        java.sql.Timestamp at = jdbc.queryForObject("SELECT trial_ends_at FROM users WHERE id = ?",
                java.sql.Timestamp.class, id);
        return at == null ? null : at.toInstant();
    }

    private boolean trialOwed(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT trial_owed FROM users WHERE id = ?", Boolean.class, id));
    }

    @Test
    @DisplayName("un iscritto di prima della V245 (il default della colonna) non ha la prova")
    void anEarlierAthleteGetsNone() {
        UUID earlier = ItUsers.insert(jdbc, "trial-earlier");

        assertThat(trialOwed(earlier)).as("il default della colonna").isFalse();
        assertThat(plans.of(earlier)).isEqualTo(PlanInForce.FREE);
        assertThat(users.startTrial(earlier, Instant.now().plus(Duration.ofDays(14))))
                .as("nemmeno chiesta direttamente").isZero();
        assertThat(trialEndsAt(earlier)).isNull();
    }

    @Test
    @DisplayName("un account nuovo salvato dall'entità nasce con la prova che gli spetta")
    void aNewAccountIsOwedIt() {
        UUID id = UUID.randomUUID();
        users.save(new UserAccount(id, "trial-new-" + id + "@example.com", "x", "Nuovo", Instant.now()));

        assertThat(trialOwed(id)).isTrue();
        assertThat(trialEndsAt(id)).isNull();
    }

    @Test
    @DisplayName("la prova aspetta l'attivazione, parte una volta, e non riparte")
    void itWaitsStartsAndStays() {
        UUID id = ItUsers.insert(jdbc, "trial-pending");
        jdbc.update("UPDATE users SET trial_owed = true, account_status = 'PENDING' WHERE id = ?", id);

        assertThat(plans.of(id)).as("in attesa").isEqualTo(PlanInForce.FREE);
        assertThat(users.startTrial(id, Instant.now().plus(Duration.ofDays(14))))
                .as("l'istruzione stessa aspetta l'attivazione").isZero();
        assertThat(trialEndsAt(id)).isNull();
        assertThat(trialOwed(id)).as("ancora dovuta").isTrue();

        jdbc.update("UPDATE users SET account_status = 'ACTIVE' WHERE id = ?", id);
        plans.forget(id);
        Instant before = Instant.now();
        assertThat(plans.of(id)).as("attivato").isEqualTo(PlanInForce.TRIAL);
        assertThat(trialEndsAt(id)).isBetween(before.plus(Duration.ofDays(14)).minusSeconds(5),
                Instant.now().plus(Duration.ofDays(14)).plusSeconds(5));
        assertThat(trialOwed(id)).isFalse();

        Instant first = trialEndsAt(id);
        assertThat(users.startTrial(id, Instant.now().plus(Duration.ofDays(30)))).as("non riparte").isZero();
        assertThat(trialEndsAt(id)).isEqualTo(first);
    }

    @Test
    @DisplayName("due richieste insieme la fanno partire una volta")
    void twoAtOnceStartOne() throws Exception {
        UUID id = ItUsers.insert(jdbc, "trial-race");
        jdbc.update("UPDATE users SET trial_owed = true WHERE id = ?", id);
        Instant until = Instant.now().plus(Duration.ofDays(14));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            CompletableFuture<Integer> one = CompletableFuture.supplyAsync(() -> await(go, () -> users.startTrial(id, until)), pool);
            CompletableFuture<Integer> two = CompletableFuture.supplyAsync(() -> await(go, () -> users.startTrial(id, until)), pool);
            go.countDown();
            assertThat(one.get(20, TimeUnit.SECONDS) + two.get(20, TimeUnit.SECONDS)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("un salvataggio dell'account letto prima della prova non la cancella")
    void aStaleSaveKeepsTheTrial() {
        UUID id = ItUsers.insert(jdbc, "trial-stale");
        jdbc.update("UPDATE users SET trial_owed = true WHERE id = ?", id);
        UserAccount readBefore = users.findById(id).orElseThrow();

        assertThat(users.startTrial(id, Instant.now().plus(Duration.ofDays(14)))).isEqualTo(1);
        readBefore.setDisplayName("Rinominato");
        users.save(readBefore);

        assertThat(trialEndsAt(id)).isNotNull();
        assertThat(trialOwed(id)).isFalse();
    }

    /**
     * La lettura del piano arriva anche da dentro una transazione in sola lettura (revisione del 22/11). Unito a quella,
     * l'UPDATE della prova falliva, la segnava da annullare, e al commit di chi chiamava arrivava
     * {@code UnexpectedRollbackException}: il {@code catch} di {@code AthletePlans} non la evitava. Con una transazione sua
     * ({@code REQUIRES_NEW}) la prova parte e la transazione di chi chiama finisce pulita.
     */
    @Test
    @DisplayName("dentro una transazione in sola lettura la prova parte, e chi chiama non viene annullato")
    void insideAReadOnlyTransaction() {
        UUID id = ItUsers.insert(jdbc, "trial-read-only");
        jdbc.update("UPDATE users SET trial_owed = true WHERE id = ?", id);
        plans.forget(id);
        TransactionTemplate readOnly = new TransactionTemplate(transactions);
        readOnly.setReadOnly(true);

        PlanInForce seen = readOnly.execute(status -> plans.of(id));

        assertThat(seen).isEqualTo(PlanInForce.TRIAL);
        assertThat(trialEndsAt(id)).isNotNull();
        assertThat(trialOwed(id)).isFalse();
    }

    @Test
    @DisplayName("il piano è FREE o PRO: PAID non c'è più, e dal 24/11 nemmeno PREMIUM (V250)")
    void theTwoPlans() {
        UUID id = ItUsers.insert(jdbc, "trial-plans");
        for (String plan : new String[] {"FREE", "PRO"}) {
            jdbc.update("UPDATE users SET plan = ? WHERE id = ?", plan, id);
        }
        for (String gone : new String[] {"PAID", "PREMIUM"}) {
            assertThatThrownBy(() -> jdbc.update("UPDATE users SET plan = ? WHERE id = ?", gone, id)).as(gone)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    private static int await(CountDownLatch go, java.util.function.IntSupplier work) {
        try {
            go.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return work.getAsInt();
    }
}
