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
        long turn = AiBudgetGuard.estimateOf("chat");
        long fit = (bucket + turn - 1) / turn;
        assertThat(granted.get()).as("senza la stima passavano tutte e venti").isEqualTo((int) fit).isLessThan(attempts);
        assertThat(refusalLines.of("athlete_token_cap")).isEqualTo(attempts - fit);
    }

    @Test
    @DisplayName("i token veri prendono il posto della stima, e una chiamata fallita la tiene finché potrebbe essere in volo")
    void theRealSpendReplacesTheEstimate() {
        Instant now = Instant.now();
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, "chat", 1_200L, null, null, null))).as("finita: i suoi token").isEqualTo(1_200);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, "chat", null, null, null, null)))
                .as("in volo o fallita: la stima del turno della chat, sette completamenti")
                .isEqualTo(AiBudgetGuard.QUESTION_ESTIMATE * AiBudgetGuard.TOOL_TURN_COMPLETIONS);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, AiBudgetGuard.PHOTO_PREFIX + "chat", null, null, null, null)))
                .isEqualTo(AiBudgetGuard.PHOTO_ESTIMATE * AiBudgetGuard.TOOL_TURN_COMPLETIONS);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, AiBudgetGuard.PHOTO_PREFIX + "meal-estimate", null, null,
                null, null))).as("una foto senza strumenti, un completamento").isEqualTo(AiBudgetGuard.PHOTO_ESTIMATE);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(now, "note", null, null, null, null)))
                .isEqualTo(AiBudgetGuard.QUESTION_ESTIMATE);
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
                .as("cinque foto in chat fallite pesano la loro stima, oltre i 187.500 di fila").isTrue();
    }

    @Test
    @DisplayName("il tetto in token della piattaforma conta le chiamate in volo alla stima")
    void thePlatformCountsTheCallsInFlight() {
        when(calls.tokensByFeatureSince(any(Instant.class), any(Instant.class))).thenReturn(List.of(
                TestLedger.tokensOf("chat", 100_000, 2), TestLedger.tokensOf("meal-estimate", 0, 4),
                TestLedger.tokensOf(AiBudgetGuard.UNCAPPED_PREFIX + "recall", 0, 500)));

        // 100.000 scritti, due turni della chat in volo (175.000 l'uno) e quattro pasti (25.000): 550.000, al tetto. Gli
        // embedding non pesano.
        assertThat(guard("", 550_000).reserve(athlete, "chat").refusal()).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard("", 550_001).reserve(athlete, "chat").refused()).isFalse();
    }

    /**
     * Un turno della chat è una riga sola e fino a sette completamenti (revisione del 22/11). Con la stima di uno, cinque
     * domande insieme di un Gratuito all'ultimo giorno della settimana passavano finché la loro stima ci stava, e poi
     * ognuna spendeva fino a sette volte tanto. Con la stima del turno passa una sola chiamata oltre quello che resta.
     *
     * <p>Il Gratuito qui ha solo il mese in euro (0,20 €, un quarto a settimana) e le cinque domande della settimana: niente
     * tetto in token, perché si misura la parte in euro. Oggi è il settimo giorno della prima settimana del suo mese, e ha
     * già speso 0,03 € dei 0,05 € della settimana: restano 0,02 €, meno di un turno (0,078 €) e più di un completamento
     * (0,011 €).
     */
    @Test
    @DisplayName("cinque domande insieme di un Gratuito all'ultimo giorno della settimana: ne passa una sola")
    void fiveQuestionsAtOnceOnTheLastDayOfTheWeek() throws Exception {
        theLedgerKeepsWhatIsWritten();
        UserAccount account = mock(UserAccount.class);
        when(account.getPlan()).thenReturn(app.myono.model.AthletePlan.FREE);
        java.time.LocalDate today = RenewalMonth.dayOf(Instant.now());
        when(account.getCreatedAt()).thenReturn(RenewalMonth.startOf(today.minusDays(6)));
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        PlanCaps.Caps free = new PlanCaps.Caps(0, 5, 16, 0, 3, 0, new java.math.BigDecimal("0.20"));
        PlanCaps.Caps paid = TestCaps.daily(1000, 16, 1000, 0);
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(),
                TestPlans.of(accounts, AdminAccounts.none()), new PlanCaps(free, paid, paid, paid, paid),
                TestCaps.monthly(calls), 1000, 0, 50, 0, 30);
        // Tre centesimi spesi stamattina in un pasto scritto: 67.440 token in uscita, non una domanda della settimana.
        ledger.called(athlete, "meal-estimate", 1, java.time.Duration.ofMinutes(1), 3 * 22_480);
        assertThat(AiSpendMeter.euros("gpt-6-luna", 0, 0, AiBudgetGuard.QUESTION_ESTIMATE))
                .as("un completamento ci starebbe").isLessThan(new java.math.BigDecimal("0.02"));

        int attempts = 5;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(attempts);
        AtomicInteger granted = new AtomicInteger();
        for (int i = 0; i < attempts; i++) {
            Thread.ofVirtual().start(() -> {
                try {
                    start.await();
                    if (!guard.reserve(athlete, AiBudgetGuard.CHAT_FEATURE).refused()) {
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

        assertThat(granted.get()).as("con la stima di un completamento ne passavano due").isEqualTo(1);
        assertThat(AiBudgetGuard.IN_FLIGHT).as("la riga resta in volo quanto un turno intero può durare")
                .isGreaterThanOrEqualTo(app.myono.config.AiConfig.REASONING_READ_TIMEOUT
                        .multipliedBy(AiBudgetGuard.TOOL_TURN_COMPLETIONS));
        assertThat(refusalLines.of("spend_day_reached") + refusalLines.of("spend_week_reached")).isEqualTo(attempts - 1);
    }

    /**
     * Una risposta senza il blocco {@code usage} (revisione del 22/11): scriveva zero token, e una chiamata pagata pesava
     * niente per sempre. Ora lascia i token nulli con il modello, e la riga pesa la stima anche dopo il volo; senza modello
     * e passato il volo resta una chiamata fallita.
     */
    @Test
    @DisplayName("una risposta senza usage lascia i token nulli con il modello, e la riga pesa la sua stima")
    void anAnswerWithoutUsageWeighsItsEstimate() {
        UUID callId = UUID.randomUUID();
        AiBudgetGuard guard = guard("", 0);
        guard.recordSpend(callId, answer(new org.springframework.ai.chat.metadata.EmptyUsage(), "gpt-6-luna-2026-09-22"));
        org.mockito.Mockito.verify(calls).recordSpend(callId, null, null, null, "gpt-6-luna-2026-09-22");
        UUID zero = UUID.randomUUID();
        guard.recordSpend(zero, answer(new org.springframework.ai.chat.metadata.DefaultUsage(0, 0), "gpt-6-luna"));
        org.mockito.Mockito.verify(calls).recordSpend(zero, null, null, null, "gpt-6-luna");
        UUID real = UUID.randomUUID();
        guard.recordSpend(real, answer(new org.springframework.ai.chat.metadata.DefaultUsage(900, 100), "gpt-6-luna"));
        org.mockito.Mockito.verify(calls).recordSpend(real, 900, 100, null, "gpt-6-luna");

        Instant old = Instant.now().minus(AiBudgetGuard.IN_FLIGHT).minusSeconds(60);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(old, "meal-estimate", null, "gpt-6-luna", null, null)))
                .as("ha risposto senza dire quanto: la stima, anche passato il volo").isEqualTo(AiBudgetGuard.QUESTION_ESTIMATE);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(old, "meal-estimate", null, null, null, null)))
                .as("senza modello: fallita").isZero();
        assertThat(TestCaps.monthly(calls).eurosOf(new AiCallMoment(old, "meal-estimate", null, "gpt-6-luna", null, null),
                Instant.now())).isPositive();
    }

    private static org.springframework.ai.chat.model.ChatResponse answer(org.springframework.ai.chat.metadata.Usage usage,
            String model) {
        return org.springframework.ai.chat.model.ChatResponse.builder()
                .generations(List.of(new org.springframework.ai.chat.model.Generation(
                        org.springframework.ai.chat.messages.AssistantMessage.builder().content("ok").build())))
                .metadata(org.springframework.ai.chat.metadata.ChatResponseMetadata.builder().model(model).usage(usage)
                        .build())
                .build();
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
