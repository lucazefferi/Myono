package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import app.hybrx.model.AiCall;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;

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
    private SimpleMeterRegistry registry;
    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        calls = Mockito.mock(AiCallRepository.class);
        when(calls.countByUserIdAndCreatedAtAfter(any(), any(Instant.class))).thenReturn(0L);
        registry = new SimpleMeterRegistry();
        // 3 a minute, 5 a day each, 50 across the platform, 2 at once.
        guard = new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(), new AiMetrics(registry),
                TestClocks.utc(), accounts, "", 3, 5, 4, 5, 5, 4, 5, 50, 2, 0, 30);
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
        // countCappedFor, not the plain count, and with four exclusions: embeddings, the advice
        // under the dashboard boxes, photographs and the reading of notes are all billed and
        // recorded, and none consumes the athlete's questions - each has a lane of its own.
        when(calls.countCappedFor(eq(athlete), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(5L);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("recording a call writes to the shared ledger regardless of which feature calls it")
    void recordsCallsAcrossFeatures() {
        guard.recordCall(athlete, "chat");
        guard.recordCall(athlete, "gym-feedback");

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
        assertThat(guard.tryAcquireCallSlot()).isTrue();
        assertThat(guard.tryAcquireCallSlot()).isTrue();

        // Third caller is refused immediately rather than queued: waiting would hold a thread and
        // a database connection, and still end in a timeout.
        assertThat(guard.tryAcquireCallSlot()).isFalse();

        guard.releaseCallSlot();
        assertThat(guard.tryAcquireCallSlot()).isTrue();
    }

    @Test
    @DisplayName("released slots are counted back")
    void releasesSlots() {
        guard.tryAcquireCallSlot();
        assertThat(guard.availableCallSlots()).isEqualTo(1);

        guard.releaseCallSlot();
        assertThat(guard.availableCallSlots()).isEqualTo(2);
    }

    /**
     * The counter has to exist for the limits to be observable, and it did not: {@code ai.refusals}
     * was declared in {@code AiMetrics} and never incremented by anybody, so the one number that
     * says "the cap is biting" read zero forever. Each reason is checked separately because they
     * mean different things operationally — a script, a full day, a busy process.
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
        when(calls.countCappedFor(eq(atTheCap), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(5L);
        guard.checkAllowance(atTheCap);
        assertThat(counter("daily_cap")).isEqualTo(1);

        guard.tryAcquireCallSlot();
        guard.tryAcquireCallSlot();
        guard.tryAcquireCallSlot();
        assertThat(counter("system_busy")).isEqualTo(1);
    }

    /** How many refusals the registry has recorded for one reason; 0 when the counter is absent. */
    private double counter(String reason) {
        Counter counter = registry.find("ai.refusals").tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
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
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(50L);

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
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(2L);
        when(calls.countWithPrefixFor(any(), any(Instant.class), anyString())).thenReturn(1L);

        // Cinque al giorno e quattro di commenti, che sono i numeri di questo test.
        AiBudgetGuard.Allowance left = guard.allowance(athlete);
        assertThat(left.left()).isEqualTo(3);
        assertThat(left.cap()).isEqualTo(5);
        assertThat(left.adviceLeft()).isEqualTo(3);
        assertThat(left.adviceCap()).isEqualTo(4);
        assertThat(left.unlimited()).isFalse();

        // Niente e' stato registrato: leggere il contatore non spende niente.
        verify(calls, never()).save(any());

        // Il registro puo' superare il tetto di uno: a schermo resta zero.
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(6L);
        when(calls.countWithPrefixFor(any(), any(Instant.class), anyString())).thenReturn(9L);
        AiBudgetGuard.Allowance finito = guard.allowance(athlete);
        assertThat(finito.left()).isZero();
        assertThat(finito.adviceLeft()).isZero();
    }

    @Test
    @DisplayName("an account with no ceiling of its own has nothing to count down")
    void anExemptAccountReadsFull() {
        UUID founder = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.getEmail()).thenReturn("Founder@Example.com");
        when(accounts.findById(founder)).thenReturn(Optional.of(account));
        AiBudgetGuard esente = new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(), new AiMetrics(registry),
                TestClocks.utc(), accounts, "founder@example.com", 3, 5, 4, 5, 5, 4, 5, 50, 2, 0, 30);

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
        // Quattro commenti automatici, cioe' il tetto dell'avviso; zero interazioni sue.
        when(calls.countWithPrefixFor(any(), any(Instant.class), anyString())).thenReturn(4L);
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(0L);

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
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(49L);

        assertThat(guard.checkAllowance(athlete)).isNull();
    }

    /** Zero switches it off, for a deployment that would rather rely on the per-athlete cap alone. */
    @Test
    @DisplayName("the day is counted from the athlete's own midnight, not a rolling 24 hours")
    void theDayStartsAtMidnight() {
        UUID athlete = UUID.randomUUID();
        Instant midnight = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(0L);

        guard.checkAllowance(athlete);

        // A rolling window means the allowance never resets: somebody who spent it over an evening
        // gets one interaction back at a time, at whatever o'clock they spent each of them, and
        // never has a fresh day. "Resets at midnight" is what a daily limit means to the person
        // subject to it, so that instant is what the count starts from.
        ArgumentCaptor<Instant> since = ArgumentCaptor.forClass(Instant.class);
        verify(calls).countCappedFor(eq(athlete), since.capture(), anyString(), anyString(), anyString(), anyString());
        assertThat(since.getValue()).isEqualTo(midnight);
    }

    @Test
    @DisplayName("a configured account is exempt from the cap")
    void aConfiguredAccountIsExempt() {
        UUID founder = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.getEmail()).thenReturn("Founder@Example.com");
        when(accounts.findById(founder)).thenReturn(Optional.of(account));
        // Far past any cap.
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(9_999L);

        var exempt = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), accounts,
                " founder@example.com , tester@example.com ", 3, 5, 4, 5, 5, 4, 5, 0, 2, 0, 30);

        assertThat(exempt.checkAllowance(founder))
                .as("the address is matched case-insensitively and trimmed")
                .isNull();
    }

    @Test
    @DisplayName("everybody else still hits the cap when one account is exempt")
    void othersStillHitTheCap() {
        UUID other = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.getEmail()).thenReturn("someone@example.com");
        when(accounts.findById(other)).thenReturn(Optional.of(account));
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(9_999L);

        var exempt = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), accounts,
                "founder@example.com", 3, 5, 4, 5, 5, 4, 5, 0, 2, 0, 30);

        assertThat(exempt.checkAllowance(other)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("with nothing configured, no account is looked up at all")
    void noConfigurationMeansNoLookup() {
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(0L);

        guard.checkAllowance(UUID.randomUUID());

        // The common case in production, and it must cost nothing: an extra read of the users
        // table before every model call, to support a feature nobody has switched on, is the kind
        // of thing that is invisible until it is the reason a page is slow.
        verifyNoInteractions(accounts);
    }

    @Test
    @DisplayName("an exempt account is still bounded by the platform ceiling")
    void exemptAccountsStillHitThePlatformCeiling() {
        UUID founder = UUID.randomUUID();
        UserAccount account = Mockito.mock(UserAccount.class);
        when(account.getEmail()).thenReturn("founder@example.com");
        when(accounts.findById(founder)).thenReturn(Optional.of(account));
        // Their own allowance is irrelevant - they are exempt from it. The deployment's is not.
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(50L);

        var exempt = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), accounts,
                "founder@example.com", 3, 5, 4, 5, 5, 4, 5, 50, 2, 0, 30);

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
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), accounts, "", 3, 5, 4, 5, 5, 4, 5, 0, 2, 0, 30);
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(999_999L);

        assertThat(unlimited.checkAllowance(athlete)).isNull();
        Mockito.verify(calls, Mockito.never())
                .countCappedAcrossAllUsers(any(Instant.class), anyString());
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
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(0L);
        when(calls.sumTokensSince(any(Instant.class))).thenReturn(400_000L);

        var capped = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(registry), TestClocks.utc(), accounts, "",
                3, 5, 4, 5, 5, 4, 5, 50, 2, 400_000, 30);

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
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(0L);

        assertThat(guard.checkAllowance(athlete)).isNull();
        Mockito.verify(calls, Mockito.never()).sumTokensSince(any(Instant.class));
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
        when(calls.countCappedFor(any(), any(Instant.class), anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> (long) ledger.get());
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(0L);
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
                .as("la quota giornaliera è cinque, e venti richieste insieme non ne fanno sei")
                .isEqualTo(5);
        assertThat(ledger.get())
                .as("e nel registro finiscono cinque righe, non una per tentativo")
                .isEqualTo(5);
    }
}
