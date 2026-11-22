package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import app.myono.ProductionSettings;
import app.myono.model.AthletePlan;
import app.myono.model.PlanInForce;
import app.myono.model.UserAccount;
import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Which plan is in force, and what that is allowed to change.
 *
 * <p>First asked for in one line: <i>"per ora separa solo utente con abbonamento / utente senza abbonamento, poi
 * decidiamo i piani"</i>. Since 22/11 the plans are three and a trial (DECISIONI 2026-11-21 (6) «I piani» and (8)), and with lotto 4
 * every plan has its own ceilings ({@link PlanCaps}): the trial those of the Premium with its own month, the Gratuito
 * questions a week and photos a month instead of a bucket a day. What is pinned here is that the plan in force picks the
 * group, that the shipped configuration says the numbers decided, and that the guard asks the month of the plan.
 */
class AthletePlanCapsTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final UUID athlete = UUID.randomUUID();
    /** Le chiamate come le leggono i secchi (04/11). */
    private final TestLedger ledger = TestLedger.on(calls);
    /** Il piano in vigore, che il guardiano chiede: si dimentica a ogni cambio, come farà la pagina «Utenti». */
    private final AthletePlans plans = TestPlans.of(accounts, AdminAccounts.none());
    @RegisterExtension
    final RefusalLines refusalLines = new RefusalLines();

    /** @param free the free plan's three ceilings a day; Pro, Premium and the trial have ten */
    private AiBudgetGuard guardWhereFreeGets(long free) {
        PlanCaps.Caps paid = TestCaps.daily(10, 10, 10, 0);
        return guardWith(new PlanCaps(TestCaps.daily(free, free, free, 0), paid, paid, paid, paid),
                TestCaps.monthly(calls));
    }

    private AiBudgetGuard guardWith(PlanCaps caps, MonthlySpend monthly) {
        return new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), plans, caps, monthly,
                100, 1000, 20, 0, 30);
    }

    private UserAccount onPlan(AthletePlan plan) {
        UserAccount account = mock(UserAccount.class);
        when(account.getPlan()).thenReturn(plan);
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        plans.forget(athlete);
        return account;
    }

    private void alreadySpent(int spent) {
        ledger.called(athlete, "chat", spent);
    }

    @Test
    @DisplayName("the same athlete is refused on the free plan and served on Pro and on Premium")
    void theplanDecidesTheCeiling() {
        // Tre al giorno sono due di fila, dieci sono quattro (04/11, i secchi): tre domande di fila stanno solo nel secondo.
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(3);

        onPlan(AthletePlan.FREE);
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        for (AthletePlan paying : new AthletePlan[] {AthletePlan.PRO, AthletePlan.PREMIUM}) {
            onPlan(paying);
            assertThat(guard.checkAllowance(athlete))
                    .as("%s: three in a row are inside the paid bucket of four", paying)
                    .isNull();
        }
    }

    /**
     * Pro e Premium non sono più lo stesso gruppo (lotto 4): con quindici domande al giorno il Pro ne ha sei di fila, il
     * Premium con cinquanta diciannove. Sette di fila stanno solo nel Premium.
     */
    @Test
    @DisplayName("Pro and Premium have ceilings of their own")
    void proAndPremiumDiffer() {
        PlanCaps.Caps pro = TestCaps.daily(15, 16, 3, 0);
        PlanCaps.Caps premium = TestCaps.daily(50, 16, 15, 0);
        AiBudgetGuard guard = guardWith(new PlanCaps(TestCaps.daily(1, 1, 1, 0), pro, premium, premium, premium),
                TestCaps.monthly(calls));
        alreadySpent(7);

        onPlan(AthletePlan.PRO);
        assertThat(guard.checkAllowance(athlete)).as("Pro").isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        onPlan(AthletePlan.PREMIUM);
        assertThat(guard.checkAllowance(athlete)).as("Premium").isNull();
    }

    /**
     * La prova vale come il Premium (DECISIONI 2026-11-21 (6) «I piani»): un Gratuito con la prova in corso ha i tetti del Premium,
     * e finita la prova torna ai suoi.
     */
    @Test
    @DisplayName("a Gratuito on the trial has the Premium's ceilings, and the free ones when it is over")
    void theTrialTakesThePremiumCeilings() {
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(3);

        UserAccount onTrial = onPlan(AthletePlan.FREE);
        when(onTrial.getTrialEndsAt()).thenReturn(Instant.now().plus(java.time.Duration.ofDays(3)));
        assertThat(guard.checkAllowance(athlete)).as("in prova").isNull();

        UserAccount trialOver = onPlan(AthletePlan.FREE);
        when(trialOver.getTrialEndsAt()).thenReturn(Instant.now().minus(java.time.Duration.ofDays(1)));
        assertThat(guard.checkAllowance(athlete)).as("prova finita")
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    /**
     * Anything that is not plainly a subscription gets the smaller allowance.
     *
     * <p>The closed direction, and the same rule as {@code AccountStatus}: a row edited by hand into
     * something this application does not recognise, or an account that is not there at all, must
     * not be handed the larger budget. Getting this backwards would make an unknown value the way
     * to spend without paying.
     */
    @Test
    @DisplayName("an unknown plan, or no account at all, is treated as not paying")
    void theUnknownIsNeverPaying() {
        // Tre al giorno sono due di fila, dieci sono quattro (04/11, i secchi): tre domande di fila stanno solo nel secondo.
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(3);

        when(accounts.findById(athlete)).thenReturn(Optional.empty());
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        UserAccount unreadable = mock(UserAccount.class);
        when(unreadable.getPlan()).thenReturn(null);
        when(accounts.findById(athlete)).thenReturn(Optional.of(unreadable));
        plans.forget(athlete);
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    /**
     * Le foto hanno una corsia loro, e non toccano quella delle domande.
     *
     * <p>Chiesto cosi': <i>"togli le foto, metti limite a 5 al giorno"</i>. Il motivo e' che
     * un'immagine finisce nel prompt come token e costa parecchie volte una frase, mentre le
     * venticinque le contavano uguali: chi mandava solo foto costava molte volte chi scriveva
     * soltanto, e nessuno dei due sembrava fare niente di strano.
     */
    @Test
    @DisplayName("le foto finite non tolgono le domande, e viceversa")
    void thephotoLaneIsSeparate() {
        AiBudgetGuard guard = guardWhereFreeGets(5);
        onPlan(AthletePlan.FREE);

        // Cinque foto spese, nessuna domanda.
        ledger.called(athlete, "photo:chat", 5);

        assertThat(guard.photoAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.PHOTO_CAP_REACHED);
        assertThat(guard.checkAllowance(athlete))
                .as("le domande scritte restano intatte")
                .isNull();
    }

    /**
     * E il conteggio delle domande non vede le foto: sono escluse dalla query, non sottratte. Le
     * domande sono le righe senza corsia, e una foto ne ha una - un prefisso che finisce con i due
     * punti; la query gira su PostgreSQL in {@code TheAthletesQuestionsAreTheRowsWithoutALaneIT}.
     */
    @Test
    @DisplayName("una foto non consuma una delle domande")
    void aPhotoIsNotAQuestion() {
        assertThat(AiBudgetGuard.PHOTO_PREFIX)
                .as("il prefisso delle foto e' una corsia, e le corsie non sono domande")
                .endsWith(":");
    }

    /**
     * And the account is read once, not at every call: the plan in force decides who is without limits and which ceilings
     * apply, and {@link AthletePlans} remembers it for ten minutes.
     */
    @Test
    @DisplayName("the account is read once, not at every call")
    void oneLookup() {
        AiBudgetGuard guard = guardWith(TestCaps.same(10, 10, 10, 0), TestCaps.monthly(calls));
        alreadySpent(0);

        guard.checkAllowance(athlete);
        guard.checkAllowance(athlete);
        guard.photoAllowance(athlete);

        verify(accounts, atMost(1)).findById(any(UUID.class));
    }

    /**
     * I numeri decisi (DECISIONI 2026-11-21 (8), la tabella; 2026-11-22 (10), punto 2), letti come li legge la produzione:
     * Spring con il profilo {@code prod} su {@code application.properties}. Un numero scritto male nel file, o un default
     * nel codice che non è quello del file, si vede qui e non nel conto.
     */
    @Test
    @DisplayName("la configurazione che parte dice i tetti decisi per ogni piano")
    void theShippedNumbersAreTheDecidedOnes() {
        PlanCaps shipped;
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(ProductionSettings.environment());
            context.register(PlanCaps.class);
            context.refresh();
            shipped = context.getBean(PlanCaps.class);
        }
        assertThat(shipped.of(PlanInForce.FREE)).as("Gratuito").isEqualTo(
                new PlanCaps.Caps(0, 5, 16, 0, 3, 200_000, new BigDecimal("0.20")));
        assertThat(shipped.of(PlanInForce.PRO)).as("Pro").isEqualTo(
                new PlanCaps.Caps(15, 0, 16, 3, 0, 1_000_000, new BigDecimal("1.00")));
        assertThat(shipped.of(PlanInForce.PREMIUM)).as("Premium").isEqualTo(
                new PlanCaps.Caps(50, 0, 16, 15, 0, 3_000_000, new BigDecimal("3.00")));
        assertThat(shipped.of(PlanInForce.TRIAL)).as("la prova: il Premium, con i suoi 1,50 €").isEqualTo(
                new PlanCaps.Caps(50, 0, 16, 15, 0, 3_000_000, new BigDecimal("1.50")));
        assertThat(shipped.of(PlanInForce.UNLIMITED)).as("Senza limiti: nessun mese, i token per quattro").isEqualTo(
                new PlanCaps.Caps(50, 0, 16, 15, 0, 2_000_000, null));
        assertThat(shipped.of(null)).as("un piano che non si sa è il Gratuito").isEqualTo(shipped.of(PlanInForce.FREE));
    }

    /**
     * Il Gratuito non ha domande al giorno (lotto 4): le sue sono 5 a settimana. Un numero al giorno di zero non chiama il
     * secchio, che con zero sarebbe un secchio da uno: due domande di fila, con la settimana che ne ha ancora, passano.
     */
    @Test
    @DisplayName("un numero al giorno di zero non è un secchio da uno")
    void aZeroADayIsNotABucketOfOne() {
        PlanCaps.Caps free = new PlanCaps.Caps(0, 5, 16, 0, 3, 0, null);
        PlanCaps.Caps paid = TestCaps.daily(10, 10, 10, 0);
        MonthlySpend monthly = mock(MonthlySpend.class);
        when(monthly.standing(any(), any(), any(), anyList())).thenReturn(standing(null, null, null));
        AiBudgetGuard guard = guardWith(new PlanCaps(free, paid, paid, paid, paid), monthly);
        onPlan(AthletePlan.FREE);
        ledger.called(athlete, "chat", 2).called(athlete, "photo:chat", 2);

        assertThat(guard.checkAllowance(athlete)).as("la terza domanda della settimana").isNull();
        assertThat(guard.photoAllowance(athlete)).as("la terza foto del mese").isNull();
    }

    /**
     * Le domande della settimana e le foto del mese del Gratuito fermano la loro corsia, e solo quella, con il motivo che
     * dice quando tornano (la settimana dopo, il rinnovo) e una riga nel registro con quello che si è fermato. Il conto è di
     * {@link MonthlySpend} ({@code MonthlySpendTest}); qui che il guardiano lo chieda e lo rispetti.
     */
    @Test
    @DisplayName("il Gratuito si ferma alle domande della settimana e alle foto del mese, ognuna nella sua corsia")
    void theFreeCountersStopTheirLane() {
        PlanCaps.Caps free = new PlanCaps.Caps(0, 5, 16, 0, 3, 0, null);
        PlanCaps.Caps paid = TestCaps.daily(10, 10, 10, 0);
        MonthlySpend monthly = mock(MonthlySpend.class);
        AiBudgetGuard guard = guardWith(new PlanCaps(free, paid, paid, paid, paid), monthly);
        onPlan(AthletePlan.FREE);

        when(monthly.standing(any(), any(), any(), anyList()))
                .thenReturn(standing(null, MonthlySpend.Stop.QUESTIONS_WEEK_REACHED, null));
        assertThat(guard.chatAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PLAN_WEEK_REACHED);
        assertThat(guard.reserve(athlete, AiBudgetGuard.CHAT_FEATURE).refusal())
                .isEqualTo(AiBudgetGuard.Refusal.PLAN_WEEK_REACHED);
        assertThat(guard.photoAllowance(athlete)).as("le domande finite non fermano le foto").isNull();
        assertThat(refusalLines.of("questions_week_reached")).isEqualTo(2);
        // Solo i messaggi in chat sono domande della settimana (Luca, 22/11): un pasto scritto, una nota, una scheda
        // scritta dal coach passano, sotto il solo tetto in euro del piano.
        assertThat(guard.checkAllowance(athlete)).as("un pasto scritto, con le domande finite").isNull();
        for (String other : new String[] {"meal-estimate", "note", "gym-plan"}) {
            assertThat(guard.reserve(athlete, other).refusal()).as(other).isNull();
        }
        assertThat(refusalLines.of("questions_week_reached")).isEqualTo(2);

        when(monthly.standing(any(), any(), any(), anyList()))
                .thenReturn(standing(null, null, MonthlySpend.Stop.PHOTOS_MONTH_REACHED));
        assertThat(guard.photoAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PLAN_MONTH_REACHED);
        assertThat(guard.chatAllowance(athlete)).as("le foto finite non fermano le domande").isNull();
        assertThat(refusalLines.of("photos_month_reached")).isEqualTo(1);
    }

    /**
     * La spesa del piano ferma ogni corsia dell'atleta, anche il lavoro che l'app fa da sola per lui (DECISIONI 2026-11-21
     * (7): «su tutte le chiamate dell'atleta, comprese quelle che fa l'app da sola»), e un admin «Senza limiti» no.
     */
    @Test
    @DisplayName("la spesa del piano ferma tutte le corsie, il servizio compreso, e mai un admin senza limiti")
    void theSpendStopsEveryLane() {
        PlanCaps.Caps pro = TestCaps.withMonth(TestCaps.daily(10, 10, 10, 0), "1.00");
        MonthlySpend monthly = mock(MonthlySpend.class);
        when(monthly.standing(any(), any(), any(), anyList()))
                .thenReturn(standing(MonthlySpend.Stop.SPEND_DAY_REACHED, null, null));
        AiBudgetGuard guard = guardWith(new PlanCaps(pro, pro, pro, pro, TestCaps.daily(10, 10, 10, 0)), monthly);
        onPlan(AthletePlan.PRO);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PLAN_DAY_REACHED);
        assertThat(guard.photoAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PLAN_DAY_REACHED);
        assertThat(guard.adviceAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PLAN_DAY_REACHED);
        assertThat(guard.reserveNoteRead(athlete, "self-report").refusal())
                .isEqualTo(AiBudgetGuard.Refusal.PLAN_DAY_REACHED);
        assertThat(guard.reserveService(athlete, "day-open").refusal()).isEqualTo(AiBudgetGuard.Refusal.PLAN_DAY_REACHED);
        assertThat(guard.allowance(athlete).left()).as("la barra dice zero, non il secchio").isZero();
        assertThat(refusalLines.of("spend_day_reached")).isEqualTo(5);
    }

    private static MonthlySpend.Standing standing(MonthlySpend.Stop spend, MonthlySpend.Stop questions,
            MonthlySpend.Stop photos) {
        LocalDate today = LocalDate.of(2026, 11, 22);
        return new MonthlySpend.Standing(RenewalMonth.containing(today, today), today, spend, questions, photos, false,
                0, 0);
    }
}
