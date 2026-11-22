package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import app.myono.model.AiCall;
import app.myono.model.UserAccount;
import app.myono.repository.AiCallMoment;
import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * I token si prenotano prima della chiamata, e un account illimitato ha anche lui un tetto in token (14/11).
 *
 * <p>Fino ad allora i token si scrivevano a chiamata finita: le otto chiamate che un atleta può avere in volo
 * ({@code SLOTS_PER_ATHLETE}) leggevano tutte lo stesso secchio, e passavano tutte su un tetto che insieme sfondavano; una
 * chiamata fallita non costava niente al tetto. E un admin ({@code ADMIN_ACCOUNTS}) saltava, con le corsie, anche
 * il tetto in token: da solo poteva spendere il fusibile di tutti.
 */
class TokensAreReservedBeforeTheCallTest {

    private static final long CAP = 500_000;

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final TestLedger ledger = TestLedger.on(calls);
    private final UUID athlete = UUID.randomUUID();
    @RegisterExtension
    final RefusalLines refusalLines = new RefusalLines();

    /** Mille domande e mille foto al giorno, perché qui decidono i token; nessun tetto della piattaforma. */
    private AiBudgetGuard guard(String unlimited, long platformTokens) {
        return new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(), TestPlans.of(accounts, new AdminAccounts(accounts, unlimited)),
                TestCaps.same(1000, 16, 1000, CAP), TestCaps.monthly(calls),
                1000, 0, 50, platformTokens, 30);
    }

    /** Ogni riga scritta dal registro finto entra nel secchio come la scrive il vero: senza token, finché la chiamata è in volo. */
    private void theLedgerKeepsWhatIsWritten() {
        when(calls.save(any(AiCall.class))).thenAnswer(asked -> {
            AiCall row = asked.getArgument(0);
            ledger.inFlight(athlete, row.getFeature(), 1);
            return row;
        });
    }

    @Test
    @DisplayName("venti prenotazioni insieme si fermano al tetto in token, contando la stima di quelle in volo")
    void parallelReservationsStopAtTheCap() throws Exception {
        theLedgerKeepsWhatIsWritten();
        AiBudgetGuard guard = guard("", 0);

        int attempts = 20;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(attempts);
        AtomicInteger granted = new AtomicInteger();
        for (int i = 0; i < attempts; i++) {
            Thread.ofVirtual().start(() -> {
                try {
                    start.await();
                    if (!guard.reserve(athlete, "chat").refused()) {
                        granted.incrementAndGet();
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();

        // Il secchio ne tiene i tre ottavi di fila; ognuna passa finché qualcosa resta, quindi l'ultima sfora di una stima.
        long bucket = AllowanceBucket.daily(CAP).capacity();
        long fit = (bucket + AiBudgetGuard.QUESTION_ESTIMATE - 1) / AiBudgetGuard.QUESTION_ESTIMATE;
        assertThat(granted.get()).as("senza la stima passavano tutte e venti").isEqualTo((int) fit).isLessThan(attempts);
        assertThat(refusalLines.of("athlete_token_cap")).isEqualTo(attempts - fit);
    }

    @Test
    @DisplayName("i token veri prendono il posto della stima, e una chiamata fallita la tiene finché potrebbe essere in volo")
    void theRealSpendReplacesTheEstimate() {
        Instant now = Instant.now();
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, "chat", 1_200L, null, null, null))).as("finita: i suoi token").isEqualTo(1_200);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, "chat", null, null, null, null)))
                .as("in volo o fallita: la stima della corsia").isEqualTo(AiBudgetGuard.QUESTION_ESTIMATE);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, AiBudgetGuard.PHOTO_PREFIX + "chat", null, null, null, null)))
                .isEqualTo(AiBudgetGuard.PHOTO_ESTIMATE);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, AiBudgetGuard.CHECK_PREFIX + "chat rewrite", null, null, null, null)))
                .isEqualTo(AiBudgetGuard.REWRITE_ESTIMATE);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, AiBudgetGuard.UNCAPPED_PREFIX + "recall", null, null, null, null)))
                .as("un embedding non scrive mai i suoi token, e non pesa").isZero();
        // Passato il tempo in cui una chiamata può essere in volo, una riga senza token è una chiamata fallita - un fornitore
        // giù, il credito finito - che non ha fatto pagare niente: un'ora di guasto spegneva il coach a tutti per un giorno.
        Instant stale = now.minus(AiBudgetGuard.IN_FLIGHT).minusSeconds(1);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(stale, "chat", null, null, null, null))).as("vecchia e senza token").isZero();
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(stale, "chat", 900L, null, null, null))).as("vecchia e finita").isEqualTo(900);

        // Sul secchio: le stesse otto chiamate, finite con poco, lasciano passare quella dopo; fallite, no.
        ledger.called(athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run", 8, java.time.Duration.ZERO, 2_000);
        assertThat(guard("", 0).reserve(athlete, "chat").refused()).as("finite con 2.000 token l'una").isFalse();

        UUID failing = UUID.randomUUID();
        ledger.inFlight(failing, AiBudgetGuard.PHOTO_PREFIX + "chat", 5);
        assertThat(guard("", 0).reserve(failing, "chat").refused())
                .as("cinque foto fallite pesano la loro stima: 200.000 sui 187.500 di fila").isTrue();
    }

    @Test
    @DisplayName("il tetto in token della piattaforma conta le chiamate in volo alla stima")
    void thePlatformCountsTheCallsInFlight() {
        when(calls.tokensByFeatureSince(any(Instant.class), any(Instant.class))).thenReturn(List.of(
                TestLedger.tokensOf("chat", 100_000, 12), TestLedger.tokensOf(AiBudgetGuard.UNCAPPED_PREFIX + "recall", 0, 500)));

        // 100.000 scritti e dodici domande in volo: 400.000, al tetto. Gli embedding non pesano.
        assertThat(guard("", 400_000).reserve(athlete, "chat").refusal()).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard("", 400_001).reserve(athlete, "chat").refused()).isFalse();
    }

    @Test
    @DisplayName("un account illimitato salta le corsie ma ha un tetto in token, quattro volte quello normale")
    void anUnlimitedAccountHasATokenCap() {
        UserAccount account = mock(UserAccount.class);
        when(account.isEnabled()).thenReturn(true);
        when(account.getEmail()).thenReturn("founder@example.com");
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        assertThat(AiBudgetGuard.UNLIMITED_TOKEN_MULTIPLE * CAP).isEqualTo(2_000_000);

        // Una giornata che a un atleta normale chiude il secchio (187.500 di fila) all'illimitato no (750.000).
        ledger.called(athlete, AiBudgetGuard.UNCAPPED_PREFIX + "recall", 1, java.time.Duration.ofMinutes(1), CAP);
        AiBudgetGuard guard = guard("founder@example.com", 0);
        assertThat(guard.reserve(athlete, "chat").refused()).isFalse();
        assertThat(guard("", 0).reserve(UUID.randomUUID(), "chat").refused()).as("l'altro, pulito, passa").isFalse();

        // Oltre il suo tetto si ferma anche lui, su ogni corsia.
        ledger.called(athlete, AiBudgetGuard.UNCAPPED_PREFIX + "recall", 1, java.time.Duration.ofMinutes(1), CAP);
        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.reservePhoto(athlete, AiBudgetGuard.PHOTO_PREFIX + "chat").refused()).isTrue();
        assertThat(guard.reserveAdvice(athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run").refused()).isTrue();
        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isTrue();
        assertThat(guard.reserveService(athlete, "insight").refused()).isTrue();
        assertThat(refusalLines.of("athlete_token_cap")).isEqualTo(5);
    }

    /** Un account illimitato non conta le domande: quattrocento in un minuto passano, finché i token ci stanno. */
    @Test
    @DisplayName("un account illimitato resta senza il secchio delle domande e il tetto di servizio")
    void anUnlimitedAccountSkipsTheLanes() {
        UserAccount account = mock(UserAccount.class);
        when(account.isEnabled()).thenReturn(true);
        when(account.getEmail()).thenReturn("founder@example.com");
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        UUID everybody = UUID.randomUUID();
        ledger.called(athlete, "chat", 400, java.time.Duration.ofMinutes(1), 10);
        ledger.called(everybody, "chat", 400, java.time.Duration.ofMinutes(1), 10);
        when(calls.countWithPrefixFor(any(), any(), anyString())).thenReturn(1_000L);
        AiBudgetGuard guard = guard("founder@example.com", 0);

        assertThat(guard.reserve(everybody, "chat").refused()).as("mille al giorno ne tengono 375 di fila").isTrue();
        assertThat(guard.reserve(athlete, "chat").refused()).isFalse();
        assertThat(guard.reserveService(everybody, "insight").refused()).isTrue();
        assertThat(guard.reserveService(athlete, "insight").refused()).isFalse();
    }
}
