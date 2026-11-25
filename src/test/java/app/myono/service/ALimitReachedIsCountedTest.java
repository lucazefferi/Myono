package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthletePlan;
import app.myono.model.UsedFeature;
import app.myono.model.UserAccount;
import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * I limiti toccati si contano per piano, senza chi, per la pagina «App» degli admin (22/11, DECISIONI 2026-11-21 (8),
 * regola 10): il registro delle chiamate non li sa, perché un rifiuto non scrive una riga. Le domande, le foto e la spesa -
 * i secchi del giorno, e dal lotto 4 il mese del piano -, e il piano in vigore dell'atleta che li tocca; una chiamata che
 * passa non conta niente.
 */
class ALimitReachedIsCountedTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final UUID athlete = UUID.randomUUID();
    private final TestLedger ledger = TestLedger.on(calls);
    private final AthletePlans plans = TestPlans.of(accounts, AdminAccounts.none());
    private final FeatureUses uses = mock(FeatureUses.class);

    /** Cinque domande e cinque foto al giorno per tutti i piani. */
    private AiBudgetGuard guard() {
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(), plans,
                TestCaps.same(5, 10, 5, 0), TestCaps.monthly(calls), 100, 1000, 20, 0, 30);
        guard.countLimitsWith(uses);
        return guard;
    }

    private void onPlan(AthletePlan plan) {
        UserAccount account = mock(UserAccount.class);
        when(account.getPlan()).thenReturn(plan);
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        plans.forget(athlete);
    }

    @Test
    @DisplayName("le domande finite del Gratuito contano LIMIT_FREE_QUESTIONS, le foto finite del Pro LIMIT_PRO_PHOTOS")
    void eachLimitIsCountedForThePlanInForce() {
        AiBudgetGuard guard = guard();
        onPlan(AthletePlan.FREE);
        ledger.called(athlete, "chat", 5);
        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        verify(uses).count(any(), eq(UsedFeature.LIMIT_FREE_QUESTIONS));

        onPlan(AthletePlan.PRO);
        ledger.called(athlete, "photo:chat", 5);
        assertThat(guard.photoAllowance(athlete)).as("le foto del giorno, tutte usate: non un secchio dal 24/11")
                .isEqualTo(AiBudgetGuard.Refusal.PHOTOS_DAY_REACHED);
        verify(uses).count(any(), eq(UsedFeature.LIMIT_PRO_PHOTOS));
    }

    /**
     * I rifiuti del mese del piano (lotto 4) contano anche loro (22/11): i messaggi in chat della settimana del Gratuito
     * come domande, le foto della settimana come foto, la spesa in euro del giorno, della settimana o del mese come spesa.
     */
    @Test
    @DisplayName("i tetti del mese del piano contano: le domande della settimana, le foto della settimana, la spesa in euro")
    void thePlanMonthCountsToo() {
        PlanCaps.Caps free = TestCaps.withMonth(new PlanCaps.Caps(0, 5, 16, 0, 3, 0, null), "0.20");
        PlanCaps.Caps pro = TestCaps.withMonth(TestCaps.daily(10, 10, 10, 0), "1.00");
        MonthlySpend monthly = mock(MonthlySpend.class);
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(), plans,
                new PlanCaps(free, pro, pro, TestCaps.daily(10, 10, 10, 0)), monthly, 100, 1000, 20, 0, 30);
        guard.countLimitsWith(uses);

        onPlan(AthletePlan.FREE);
        when(monthly.standing(any(), any(), any(), anyList())).thenReturn(standing(null,
                MonthlySpend.Stop.QUESTIONS_WEEK_REACHED, MonthlySpend.Stop.PHOTOS_WEEK_REACHED));
        assertThat(guard.chatAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PLAN_WEEK_REACHED);
        verify(uses).count(any(), eq(UsedFeature.LIMIT_FREE_QUESTIONS));
        assertThat(guard.photoAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PHOTOS_WEEK_REACHED);
        verify(uses).count(any(), eq(UsedFeature.LIMIT_FREE_PHOTOS));

        onPlan(AthletePlan.PRO);
        when(monthly.standing(any(), any(), any(), anyList()))
                .thenReturn(standing(MonthlySpend.Stop.SPEND_WEEK_REACHED, null, null));
        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PLAN_WEEK_REACHED);
        verify(uses).count(any(), eq(UsedFeature.LIMIT_PRO_SPEND));
    }

    private static MonthlySpend.Standing standing(MonthlySpend.Stop spend, MonthlySpend.Stop questions,
            MonthlySpend.Stop photos) {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 11, 22);
        return new MonthlySpend.Standing(RenewalMonth.containing(today, today), today, spend, questions, photos, false,
                0, 0, 0);
    }

    @Test
    @DisplayName("una domanda che passa non conta niente")
    void aCallThatPassesCountsNothing() {
        AiBudgetGuard guard = guard();
        onPlan(AthletePlan.PRO);
        assertThat(guard.checkAllowance(athlete)).isNull();
        verify(uses, never()).count(any(), eq(UsedFeature.LIMIT_PRO_QUESTIONS));
    }

    @Test
    @DisplayName("ogni piano e ogni limite ha la sua chiave, e «Senza limiti» nessuna")
    void everyPlanHasItsKey() {
        for (app.myono.model.PlanInForce plan : app.myono.model.PlanInForce.values()) {
            for (UsedFeature.Limit limit : UsedFeature.Limit.values()) {
                if (plan == app.myono.model.PlanInForce.UNLIMITED) {
                    assertThat(UsedFeature.limitOf(plan, limit)).isNull();
                } else {
                    assertThat(UsedFeature.limitOf(plan, limit).name()).isEqualTo("LIMIT_" + plan + "_" + limit);
                }
            }
        }
    }
}
