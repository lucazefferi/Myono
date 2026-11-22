package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.model.AiCall;
import app.myono.model.UserAccount;
import app.myono.repository.AiCallRepository;
import app.myono.repository.AiCallMoment;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Tests for the AI spending limits (spec §9.9).
 *
 * <p>These limits exist for abuse and for runaway bugs, not for the average user — so what matters
 * is that each one refuses independently of the others, and that they protect the athlete's total
 * spend rather than one feature's.
 */
class AiBudgetGuardTest {

    private AiCallRepository calls;
    private final UserAccountRepository accounts = Mockito.mock(UserAccountRepository.class);
    private AiBudgetGuard guard;
    /** Le chiamate degli atleti come le leggono i secchi (04/11). */
    private TestLedger ledger;
    @org.junit.jupiter.api.extension.RegisterExtension
    final RefusalLines refusalLines = new RefusalLines();
    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        calls = Mockito.mock(AiCallRepository.class);
        ledger = TestLedger.on(calls);
        // 3 a minute, 5 a day each, 50 across the platform, 2 at once.
        guard = new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(), TestPlans.of(accounts, AdminAccounts.none()),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 50, 2, 0, 30);
    }

    @Test
    @DisplayName("calls within the per-minute limit are allowed")
    void allowsWithinRate() {
        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.checkAllowance(athlete)).isNull();
    }

    @Test
    @DisplayName("one call past the per-minute limit is refused")
    void refusesBeyondRate() {
        for (int i = 0; i < 3; i++) {
            guard.checkAllowance(athlete);
        }

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.TOO_FAST);
    }

    @Test
    @DisplayName("the daily cap is counted from the shared ai_calls ledger, not from memory")
    void refusesBeyondDailyCap() {
        // Counting in the database is what stops a restart handing out a fresh allowance.
        // Since 04/11 a bucket over the ledger's last day (AllowanceBucket): five a day here is two in a row, and five
        // questions a minute ago leave it empty. The rows without a lane only: embeddings, the advice under the dashboard
        // boxes, photographs and the reading of notes each have a lane of their own.
        ledger.called(athlete, "chat", 5);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("recording a call writes to the shared ledger regardless of which feature calls it")
    void recordsCallsAcrossFeatures() {
        guard.recordCall(athlete, "chat");
        guard.recordCall(athlete, "gym-summary");

        Mockito.verify(calls, Mockito.times(2)).save(Mockito.any(AiCall.class));
    }

    @Test
    @DisplayName("limits apply per athlete, not globally")
    void limitsArePerAthlete() {
        UUID other = UUID.randomUUID();
        for (int i = 0; i < 4; i++) {
            guard.checkAllowance(athlete);
        }

        // One athlete exhausting their allowance must not silence everyone else.
        assertThat(guard.checkAllowance(other)).isNull();
    }

    @Test
    @DisplayName("concurrent calls are capped and slots are returned")
    void capsConcurrentCalls() {
        assertThat(guard.tryAcquireCallSlot(athlete)).isTrue();
        assertThat(guard.tryAcquireCallSlot(athlete)).isTrue();

        // Third caller is refused immediately rather than queued: waiting would hold a thread and
        // a database connection, and still end in a timeout.
        assertThat(guard.tryAcquireCallSlot(athlete)).isFalse();

        guard.releaseCallSlot(athlete);
        assertThat(guard.tryAcquireCallSlot(athlete)).isTrue();
    }

    @Test
    @DisplayName("released slots are counted back")
    void releasesSlots() {
        guard.tryAcquireCallSlot(athlete);
        assertThat(guard.availableCallSlots()).isEqualTo(1);

        guard.releaseCallSlot(athlete);
        assertThat(guard.availableCallSlots()).isEqualTo(2);
    }

    /**
     * A refusal has to leave a trace for the limits to be observable, and it did not: a counter,
     * {@code ai.refusals}, was declared and never incremented by anybody, so the one number that
     * says "the cap is biting" read zero forever. Since 12/11 the trace is a line in the log, one per
     * refusal, with its reason (the counters went with the actuator pages nobody could read). Each
     * reason is checked separately because they mean different things operationally — a script, a
     * full day, a busy process.
     */
    @Test
    @DisplayName("every refusal is counted, by reason")
    void countsRefusalsByReason() {
        for (int i = 0; i < 4; i++) {
            guard.checkAllowance(athlete);
        }
        assertThat(counter("too_fast")).isEqualTo(1);

        // A different athlete, because this one's per-minute limit is already spent and would be
        // refused for the wrong reason.
        UUID atTheCap = UUID.randomUUID();
        ledger.called(atTheCap, "chat", 5);
        guard.checkAllowance(atTheCap);
        assertThat(counter("daily_cap")).isEqualTo(1);

        guard.tryAcquireCallSlot(athlete);
        guard.tryAcquireCallSlot(athlete);
        guard.tryAcquireCallSlot(athlete);
        assertThat(counter("system_busy")).isEqualTo(1);
    }

    /** How many refusals the log has for one reason. */
    private long counter(String reason) {
        return refusalLines.of(reason);
    }

    /**
     * The limit the class documented for months and nothing implemented. The per-athlete cap bounds
     * one person and says nothing about a hundred of them, or about a job that walks every athlete
     * calling the model for each - so this is the one that cannot be exceeded however many accounts
     * exist.
     */
    @Test
    @DisplayName("the platform ceiling refuses an athlete who is well inside their own allowance")
    void refusesBeyondThePlatformCap() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(50L);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        // Distinguishable from a personal cap where it matters: in the metric, not in the message.
        assertThat(counter("platform_cap")).isEqualTo(1);
        assertThat(counter("daily_cap")).isZero();
    }

    /**
     * The same two ceilings, this time as two numbers on the screen.
     *
     * <p>"Metti un contatore delle interazioni rimanenti giornaliero, sia commenti automatici che
     * domande, in generale i due contatori per i due tetti."
     *
     * <p>The reading counts and never records — that is the whole reason {@code dailyCap} is
     * private, and a screen must not become the one caller that can consult an allowance without
     * spending it. What is guarded here besides the arithmetic is the floor at zero: the ledger can
     * overshoot a ceiling by one, because a call is recorded when it starts and the check passed an
     * instant earlier, and "-1 questions left" is a number that means nothing to the person reading
     * it.
     */
    @Test
    @DisplayName("both counters read what is left, and neither goes below zero")
    void theAllowanceIsReadableWithoutSpendingIt() {
        ledger.called(athlete, "chat", 1).called(athlete, "advice:box-load", 1);

        // Cinque al giorno e quattro di commenti, che sono i numeri di questo test: due di fila per secchio (04/11).
        AiBudgetGuard.Allowance left = guard.allowance(athlete);
        assertThat(left.left()).isEqualTo(1);
        assertThat(left.cap()).isEqualTo(2);
        assertThat(left.adviceLeft()).isEqualTo(1);
        assertThat(left.adviceCap()).isEqualTo(2);
        assertThat(left.unlimited()).isFalse();

        // Niente e' stato registrato: leggere il contatore non spende niente.
        verify(calls, never()).save(any());

        // Il registro puo' superare il tetto: a schermo resta zero.
        ledger.called(athlete, "chat", 6).called(athlete, "advice:box-load", 9);
        AiBudgetGuard.Allowance finito = guard.allowance(athlete);
        assertThat(finito.left()).isZero();
        assertThat(finito.adviceLeft()).isZero();
    }

    @Test
    @DisplayName("an account with no ceiling of its own has nothing to count down")
    void anExemptAccountReadsFull() {
        UUID founder = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.isEnabled()).thenReturn(true);
        when(account.getEmail()).thenReturn("Founder@Example.com");
        when(accounts.findById(founder)).thenReturn(Optional.of(account));
        AiBudgetGuard esente = new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(), TestPlans.of(accounts, new AdminAccounts(accounts, "founder@example.com")),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 50, 2, 0, 30);

        AiBudgetGuard.Allowance left = esente.allowance(founder);
        assertThat(left.unlimited()).isTrue();
        assertThat(left.left()).isEqualTo(5);
        assertThat(left.adviceLeft()).isEqualTo(4);
    }

    /**
     * The two ceilings are two, and the sentence on the screen has to say so.
     *
     * <p>Asked from production with a screenshot: "mi dice che non posso più fare interazioni AI ma
     * posso comunque mandare messaggi nella chat e ricevere risposta, è normale?". It is — that is
     * the design. Advice nobody asked for has its own smaller allowance, so a home page filling
     * several panels on load cannot spend the day before the athlete has typed anything; their own
     * questions come out of a separate, larger one.
     *
     * <p>What was wrong is what it said. "Hai esaurito le interazioni AI di oggi" claims the whole
     * allowance is gone, which is false at the moment it appears and is exactly why it was reported
     * as a possible defect. The message and the rule are one thing: this holds both.
     */
    @Test
    @DisplayName("the advice ceiling stops the unasked-for comments and leaves the questions alone")
    void theAdviceCeilingIsItsOwn() throws java.io.IOException {
        // Quattro commenti automatici un minuto fa: il loro secchio è vuoto; zero interazioni sue.
        ledger.called(athlete, "advice:box-load", 4);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(0L);

        assertThat(guard.adviceAllowance(athlete))
                .as("the box comments stop")
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(counter("advice_cap")).isEqualTo(1);

        assertThat(guard.checkAllowance(athlete))
                .as("and the athlete can still ask, which is the whole point of two ceilings")
                .isNull();

        for (java.nio.file.Path bundle : java.util.List.of(
                java.nio.file.Path.of("src/main/resources/messages.properties"),
                java.nio.file.Path.of("src/main/resources/messages_it.properties"))) {
            String riga = java.nio.file.Files.readString(bundle, java.nio.charset.StandardCharsets.UTF_8)
                    .lines()
                    .filter(l -> l.startsWith("dashboard.comment.error.dailyCap="))
                    .findFirst()
                    .orElseThrow();
            assertThat(riga)
                    .as("%s must not tell somebody who can still ask that they cannot", bundle)
                    .doesNotContain("esaurito le interazioni")
                    .doesNotContain("used today's AI allowance");
        }
    }

    @Test
    @DisplayName("below the platform ceiling nothing is refused")
    void allowsBelowThePlatformCap() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(49L);

        assertThat(guard.checkAllowance(athlete)).isNull();
    }

    /**
     * Un secchio, non un giorno (04/11, Luca: «fargli raggiungere il limite al mattino e poi costringere l'utente ad
     * aspettare fino al giorno dopo non va bene»). Cinque al giorno sono due di fila e una ogni 4 ore e 48: vuotato un'ora
     * fa resta vuoto, vuotato cinque ore fa ce n'è di nuovo una.
     */
    @Test
    @DisplayName("il secchio vuoto si riempie in ore, non all'indomani")
    void theBucketRefillsWithinHours() {
        UUID early = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        ledger.called(early, "chat", 2, java.time.Duration.ofHours(5), 0)
                .called(recent, "chat", 2, java.time.Duration.ofHours(1), 0);

        assertThat(guard.checkAllowance(early)).isNull();
        assertThat(guard.checkAllowance(recent)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("a configured account is exempt from the cap")
    void aConfiguredAccountIsExempt() {
        UUID founder = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.isEnabled()).thenReturn(true);
        when(account.getEmail()).thenReturn("Founder@Example.com");
        when(accounts.findById(founder)).thenReturn(Optional.of(account));
        // Far past any cap.
        ledger.called(founder, "chat", 50);

        var exempt = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), TestPlans.of(accounts, new AdminAccounts(accounts, " founder@example.com , tester@example.com ")),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 0, 2, 0, 30);

        assertThat(exempt.checkAllowance(founder))
                .as("the address is matched case-insensitively and trimmed")
                .isNull();
    }

    @Test
    @DisplayName("everybody else still hits the cap when one account is exempt")
    void othersStillHitTheCap() {
        UUID other = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.isEnabled()).thenReturn(true);
        when(account.getEmail()).thenReturn("someone@example.com");
        when(accounts.findById(other)).thenReturn(Optional.of(account));
        ledger.called(other, "chat", 50);

        var exempt = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), TestPlans.of(accounts, new AdminAccounts(accounts, "founder@example.com")),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 0, 2, 0, 30);

        assertThat(exempt.checkAllowance(other)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    /**
     * Until 22/11 this said «with nothing configured, no account is looked up at all». Since then the plan in force
     * decides the ceilings and who is without limits, and reading it is what starts a new account's trial
     * ({@link AthletePlans}), so the account is read; but once for ten minutes, never before every call.
     */
    @Test
    @DisplayName("an account is looked up once, not before every model call")
    void oneLookupNotOnePerCall() {
        UUID someone = UUID.randomUUID();

        guard.checkAllowance(someone);
        guard.adviceAllowance(someone);
        guard.checkAllowance(someone);

        // An extra read of the users table before every model call is the kind of thing that is invisible until it
        // is the reason a page is slow.
        Mockito.verify(accounts, Mockito.atMost(1)).findById(any(UUID.class));
    }

    @Test
    @DisplayName("an exempt account is still bounded by the platform ceiling")
    void exemptAccountsStillHitThePlatformCeiling() {
        UUID founder = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.isEnabled()).thenReturn(true);
        when(account.getEmail()).thenReturn("founder@example.com");
        when(accounts.findById(founder)).thenReturn(Optional.of(account));
        // Their own allowance is irrelevant - they are exempt from it. The deployment's is not.
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(50L);

        var exempt = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), TestPlans.of(accounts, new AdminAccounts(accounts, "founder@example.com")),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 50, 2, 0, 30);

        // Exemption used to return early and skip the ceiling with it, so the one limit that bounds
        // the bill however many accounts exist did not apply to the accounts allowed to call freely.
        assertThat(exempt.checkAllowance(founder))
                .as("exempt from their own cap, never from the deployment's")
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(exempt.adviceAllowance(founder))
                .as("and the same on the separate advice budget")
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("a platform cap of zero means no platform cap")
    void zeroDisablesThePlatformCap() {
        var unlimited = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), TestPlans.of(accounts, AdminAccounts.none()),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 0, 2, 0, 30);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(999_999L);

        assertThat(unlimited.checkAllowance(athlete)).isNull();
        Mockito.verify(calls, Mockito.never())
                .countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString());
    }

    /**
     * Il tetto della piattaforma contato in token, e non solo in chiamate.
     *
     * <p>Una chiamata non è una chiamata: un turno in cui il coach usa tre strumenti sono quattro
     * completamenti su una riga sola del registro, e una foto sono migliaia di token in una. Il
     * tetto sulle righe limita quante volte si parla al provider e non quanto gli si dice, che è la
     * metà della bolletta che non era limitata da niente. Audit di sicurezza del settembre 2026,
     * M-8.
     */
    @Test
    @DisplayName("il tetto in token della piattaforma rifiuta chi è dentro la propria quota")
    void thePlatformTokenCeilingRefuses() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(0L);
        when(calls.tokensByFeatureSince(any(Instant.class), any(Instant.class)))
                .thenReturn(java.util.List.of(TestLedger.tokensOf("chat", 400_000, 0)));

        var capped = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), TestPlans.of(accounts, AdminAccounts.none()),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 50, 2, 400_000, 30);

        assertThat(capped.checkAllowance(athlete))
                .as("dentro la propria quota, e la piattaforma ha comunque speso la giornata")
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(counter("platform_token_cap"))
                .as("un limite senza un contatore dietro è una convinzione")
                .isEqualTo(1);
    }

    /** E zero lo spegne, come per il tetto sulle chiamate: non è un default che sorprende. */
    @Test
    @DisplayName("un tetto in token di zero non viene nemmeno contato")
    void zeroDisablesTheTokenCap() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(0L);

        assertThat(guard.checkAllowance(athlete)).isNull();
        Mockito.verify(calls, Mockito.never()).tokensByFeatureSince(any(Instant.class), any(Instant.class));
    }

    /**
     * Contare e scrivere sono un passo solo.
     *
     * <p>Ogni tetto qui era leggi-confronta-scrivi con niente in mezzo: venti richieste simultanee
     * leggevano tutte ventiquattro su venticinque e scrivevano tutte. Due schede aperte bastavano,
     * e nel registro non si vedeva nulla di strano — solo un atleta che quel giorno aveva fatto
     * qualche chiamata in più. Audit di sicurezza del settembre 2026, M-7.
     *
     * <p>Il registro è simulato da un contatore che {@code save} incrementa e che il conteggio
     * legge, con una pausa in mezzo: è la finestra in cui la versione vecchia lasciava passare
     * tutti. Con il lock per atleta il risultato è esatto, non probabile.
     */
    @Test
    @DisplayName("venti prenotazioni simultanee non superano la quota di cinque")
    void reservingIsOneStep() throws Exception {
        java.util.concurrent.atomic.AtomicInteger ledger =
                new java.util.concurrent.atomic.AtomicInteger();
        when(calls.momentsFor(any(), any())).thenAnswer(invocation -> java.util.Collections.nCopies(ledger.get(),
                new AiCallMoment(Instant.now().minusSeconds(1), "chat", 0L, null, null, null)));
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(0L);
        when(calls.save(any(AiCall.class))).thenAnswer(invocation -> {
            Thread.sleep(2);
            ledger.incrementAndGet();
            return invocation.getArgument(0);
        });

        int attempts = 20;
        var start = new java.util.concurrent.CountDownLatch(1);
        var done = new java.util.concurrent.CountDownLatch(attempts);
        var granted = new java.util.concurrent.atomic.AtomicInteger();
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
        assertThat(done.await(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

        assertThat(granted.get())
                .as("il secchio ne tiene due di fila, e venti richieste insieme non ne fanno tre")
                .isEqualTo(2);
        assertThat(ledger.get())
                .as("e nel registro finiscono due righe, non una per tentativo")
                .isEqualTo(2);
    }
}
