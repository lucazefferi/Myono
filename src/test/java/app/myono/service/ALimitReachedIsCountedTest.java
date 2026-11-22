package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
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
 * regola 10): il registro delle chiamate non li sa, perché un rifiuto non scrive una riga. Le domande, le foto, e il piano
 * in vigore dell'atleta che li tocca; una chiamata che passa non conta niente.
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
        verify(uses).count(UsedFeature.LIMIT_FREE_QUESTIONS);

        onPlan(AthletePlan.PRO);
        ledger.called(athlete, "photo:chat", 5);
        assertThat(guard.photoAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.PHOTO_CAP_REACHED);
        verify(uses).count(UsedFeature.LIMIT_PRO_PHOTOS);
    }

    @Test
    @DisplayName("una domanda che passa non conta niente")
    void aCallThatPassesCountsNothing() {
        AiBudgetGuard guard = guard();
        onPlan(AthletePlan.PREMIUM);
        assertThat(guard.checkAllowance(athlete)).isNull();
        verify(uses, never()).count(UsedFeature.LIMIT_PREMIUM_QUESTIONS);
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
